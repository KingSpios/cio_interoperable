package com.cio.createinteroperable.towntopia;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.social.ThoughtIcon;
import com.cio.createinteroperable.urbandecor.UrbanDishwasherBlockEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A resident at their house's dishwasher ({@link TowntopiaDishwashers}).
 *
 * <p><b>Load</b>: WALK to the machine holding the tool (a display copy; the real one stays in the pack until it goes
 * in), FACE it, ACT (bends down; at 0.5 s the tool goes from the pack into a free drum slot, POWER is switched on if
 * it was off and START pressed), then a "yes" (cycle running) or a "no" and a shrug (it would not start: the tool goes
 * back into the pack).</p>
 *
 * <p><b>Collect</b>: WALK, FACE, ACT (the tool goes from the drum back into the pack), then shows it off for a moment
 * with the pride thought if it came out enchanted. With {@code after} set (leaving for work) that activity is handed
 * back when done.</p>
 */
public final class DishwasherActivity extends Activity {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int WALK_TIMEOUT = 300;
    private static final int FACE_TICKS = 12;
    private static final int ACT_AT = 10;
    private static final int ACT_TICKS = 24;
    private static final int RESULT_TICKS = 30;
    private static final int BUBBLE_TICKS = 70;
    private static final float WALK_SPEED = 0.5F;

    private enum Phase { WALK, FACE, ACT, RESULT }

    private final Building house;
    private final BlockPos machinePos;
    private final BlockPos stand;
    private final boolean collecting;
    /** Load: the pack slot of the tool. Collect: the drum slot. */
    private final int slot;
    @Nullable
    private final Activity after;
    private Phase phase = Phase.WALK;
    private int ticks;
    private boolean succeeded;
    private boolean handedBack;

    private DishwasherActivity(Building house, BlockPos machinePos, BlockPos stand, boolean collecting, int slot,
                               @Nullable Activity after) {
        this.house = house;
        this.machinePos = machinePos;
        this.stand = stand;
        this.collecting = collecting;
        this.slot = slot;
        this.after = after;
    }

    public static DishwasherActivity load(Building house, BlockPos machine, BlockPos stand, int packSlot) {
        return new DishwasherActivity(house, machine, stand, false, packSlot, null);
    }

    public static DishwasherActivity collect(Building house, BlockPos machine, BlockPos stand, int drumSlot,
                                             @Nullable Activity after) {
        return new DishwasherActivity(house, machine, stand, true, drumSlot, after);
    }

    @Override
    public String name() {
        return this.collecting ? "DISHWASHER_COLLECT" : "DISHWASHER_LOAD";
    }

    @Override
    protected void start(Context ctx) {
        LOGGER.info("[tt33] {} {} started: machine {} (stand {})", ctx.npc().getNpcId(), this.name(), this.machinePos,
            this.stand);
        ctx.model().stopMoving();
        if (!this.collecting) {
            ItemStack tool = ctx.npc().getInventory().getSlot(this.slot);
            if (!tool.isEmpty()) {
                ctx.npc().holdDisplayItem(tool, ctx.level().getGameTime() + WALK_TIMEOUT + FACE_TICKS + ACT_TICKS);
            }
        }
        this.resetMove();
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (npc == null || !npc.isAlive() || npc.isSleeping() || !this.house.isValid()) {
            return this.finish(ctx, Status.FAILED);
        }
        UrbanDishwasherBlockEntity machine = TowntopiaDishwashers.machineAt(level, this.machinePos);
        if (machine == null) {
            LOGGER.info("[tt33] {} {} gave up: machine gone", npc.getNpcId(), this.name());
            if (this.collecting) {
                TowntopiaDishwashers.clearClaim(npc);
            }
            return this.finish(ctx, Status.FAILED);
        }
        this.ticks++;
        switch (this.phase) {
            case WALK -> {
                if (this.moveTo(ctx, this.stand, WALK_SPEED) && this.near(npc)) {
                    this.enter(Phase.FACE);
                } else if (this.ticks > WALK_TIMEOUT || this.moveFailed(ctx, this.stand)) {
                    LOGGER.info("[tt33] {} {} could not reach {} (stand {})", npc.getNpcId(), this.name(),
                        this.machinePos, this.stand);
                    return this.finish(ctx, Status.FAILED);
                }
            }
            case FACE -> {
                face(npc, this.machinePos);
                if (this.ticks >= FACE_TICKS) {
                    npc.setAnimation(VillagerAnimationState.PLANT);
                    this.enter(Phase.ACT);
                }
            }
            case ACT -> {
                face(npc, this.machinePos);
                if (this.ticks == ACT_AT) {
                    this.succeeded = this.collecting ? this.take(npc, level, machine) : this.put(npc, level, machine);
                }
                if (this.ticks >= ACT_TICKS) {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    this.react(ctx);
                    this.enter(Phase.RESULT);
                }
            }
            case RESULT -> {
                if (this.ticks >= RESULT_TICKS) {
                    npc.clearDisplayItem();
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    return this.finish(ctx, this.succeeded ? Status.DONE : Status.FAILED);
                }
            }
        }
        return Status.RUNNING;
    }

    /** Load: pack -> drum, POWER on if needed, START. Undone (tool back in the pack) if the cycle does not start. */
    private boolean put(NpcEntity npc, ServerLevel level, UrbanDishwasherBlockEntity machine) {
        InventoryManager inv = npc.getInventory();
        ItemStack tool = inv.getSlot(this.slot);
        int drum = machine.freeSlot();
        if (!TowntopiaDishwashers.isCandidate(level, tool) || drum < 0 || !machine.couldRunCycle()) {
            LOGGER.info("[tt33] {} dishwasher load cancelled: {}", npc.getNpcId(), drum < 0 ? "drum full"
                : !machine.couldRunCycle() ? "machine not ready" : "tool no longer in the pack");
            return false;
        }
        npc.clearDisplayItem();
        inv.setSlot(this.slot, ItemStack.EMPTY);
        machine.setItem(drum, tool);
        if (!machine.isSwitchOn()) {
            machine.toggleSwitch();
        }
        machine.toggleStart();
        if (!machine.isRunning()) {
            machine.setItem(drum, ItemStack.EMPTY);
            inv.setSlot(this.slot, tool);
            LOGGER.info("[tt33] {} dishwasher at {} would not start, took {} back", npc.getNpcId(), this.machinePos,
                tool.getHoverName().getString());
            return false;
        }
        TowntopiaDishwashers.setClaim(npc, level, this.machinePos, drum, tool);
        LOGGER.info("[tt33] {} loaded {} into the dishwasher at {} (slot {}), cycle started", npc.getNpcId(),
            tool.getHoverName().getString(), this.machinePos, drum);
        return true;
    }

    /** Collect: drum -> pack, then the claim is done. */
    private boolean take(NpcEntity npc, ServerLevel level, UrbanDishwasherBlockEntity machine) {
        ItemStack tool = machine.getItem(this.slot);
        if (tool.isEmpty() || machine.isRunning()) {
            LOGGER.info("[tt33] {} dishwasher collect cancelled: {}", npc.getNpcId(),
                tool.isEmpty() ? "slot empty" : "cycle running again");
            if (tool.isEmpty()) {
                TowntopiaDishwashers.clearClaim(npc);
            }
            return false;
        }
        if (!npc.getInventory().addItem(tool.copy())) {
            LOGGER.info("[tt33] {} dishwasher collect: pack full", npc.getNpcId());
            return false;
        }
        machine.setItem(this.slot, ItemStack.EMPTY);
        TowntopiaDishwashers.clearClaim(npc);
        npc.holdDisplayItem(tool, level.getGameTime() + RESULT_TICKS + ACT_TICKS);
        LOGGER.info("[tt33] {} collected {} from the dishwasher at {} (enchanted: {})", npc.getNpcId(),
            tool.getHoverName().getString(), this.machinePos, tool.isEnchanted());
        return tool.isEnchanted();
    }

    private void react(Context ctx) {
        NpcEntity npc = ctx.npc();
        ctx.level().playSound(null, npc.getX(), npc.getY(), npc.getZ(),
            this.succeeded ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
        if (!this.succeeded) {
            npc.setAnimation(VillagerAnimationState.SHRUG);
        } else if (this.collecting) {
            ThoughtIcon pride = icon("EMOTE_PRIDE");
            if (pride != null) {
                ctx.brain().showIcon(pride, BUBBLE_TICKS, ctx.level());
            }
        }
    }

    private Status finish(Context ctx, Status status) {
        if (!this.handedBack) {
            this.handedBack = true;
            if (this.after != null) {
                ctx.brain().forceActivity(this.after);
            }
        }
        return status;
    }

    @Override
    public void stop(Context ctx) {
        LOGGER.info("[tt33] {} stopped (phase {})", this.name(), this.phase);
        if (ctx.npc() != null) {
            ctx.npc().clearDisplayItem();
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
    }

    private void enter(Phase next) {
        this.phase = next;
        this.ticks = 0;
    }

    private boolean near(NpcEntity npc) {
        return npc.position().distanceToSqr(Vec3.atBottomCenterOf(this.stand)) <= 2.25;
    }

    @Nullable
    private static ThoughtIcon icon(String name) {
        try {
            return Enum.valueOf(ThoughtIcon.class, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void face(NpcEntity npc, BlockPos block) {
        Vec3 dir = Vec3.atCenterOf(block).subtract(npc.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.getLookControl().setLookAt(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5, 30.0F, 30.0F);
    }
}
