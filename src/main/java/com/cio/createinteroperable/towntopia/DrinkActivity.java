package com.cio.createinteroperable.towntopia;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.cio.createinteroperable.compat.TowntopiaWater;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * A villager drinking (see {@link TowntopiaThirst}). It walks to the tile in front of the sink, basin or cauldron (or
 * the shore, for open water), faces it, and plays TownTopia's eating animation with a water bottle in the hand and the
 * vanilla drinking sound; the water is drawn from the fixture in real mB, one drink at a time, until it has had enough
 * or the supply runs out. From open water it first bends down (the planting animation). A carried bottle is drunk where
 * the villager stands (the empty bottle goes back into the pack).
 */
public final class DrinkActivity extends Activity {
    private static final Logger LOGGER = LogUtils.getLogger();

    public enum Kind { SINK, CAULDRON, BOTTLE, SOURCE }

    private static final float WALK_SPEED = 0.55F;
    private static final int WALK_TIMEOUT = 300;
    private static final int DIP_TICKS = 40;
    /** TownTopia's eating clip. */
    private static final int CLIP_TICKS = 141;
    private static final int MAX_DRINKS = 4;

    private enum Phase { WALK, DIP, DRINK }

    private final Kind kind;
    @Nullable
    private final BlockPos target;
    @Nullable
    private final BlockPos stand;
    private Phase phase;
    private int ticks;
    private int clipLeft;
    private int drinks;
    private boolean clipRunning;
    /** Set when this activity itself returns DONE / FAILED, so {@link #stop} can tell a cut-off drink from an end. */
    private boolean ended;

    public DrinkActivity(Kind kind, @Nullable BlockPos target, @Nullable BlockPos stand) {
        this.kind = kind;
        this.target = target;
        this.stand = stand;
        this.phase = kind == Kind.BOTTLE ? Phase.DRINK : Phase.WALK;
    }

    @Override
    public String name() {
        return "drink";
    }

    @Override
    protected void start(Context ctx) {
        ctx.model().stopMoving();
    }

    @Override
    protected Status tick(Context ctx) {
        Status status = this.step(ctx);
        if (status != Status.RUNNING) {
            this.ended = true;
        }
        return status;
    }

    private Status step(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (npc == null || !npc.isAlive() || npc.isSleeping()) {
            return Status.FAILED;
        }
        this.ticks++;
        switch (this.phase) {
            case WALK -> {
                if (this.moveTo(ctx, this.stand, WALK_SPEED) && this.near(npc)) {
                    this.resetMove();
                    ctx.model().stopMoving();
                    this.face(npc);
                    this.enter(this.kind == Kind.SOURCE ? Phase.DIP : Phase.DRINK);
                    if (this.kind == Kind.SOURCE) {
                        npc.startWorkAnimation(VillagerAnimationState.PLANT, 1.0F);
                    }
                } else if (this.ticks > WALK_TIMEOUT || this.moveFailed(ctx, this.stand)) {
                    LOGGER.info("[tt34] {} could not reach the {} at {}", npc.getNpcId(), this.kind, this.target);
                    return Status.FAILED;
                }
            }
            case DIP -> {
                this.face(npc);
                if (this.ticks >= DIP_TICKS) {
                    this.enter(Phase.DRINK);
                }
            }
            case DRINK -> {
                return this.drink(ctx, npc, level);
            }
        }
        return Status.RUNNING;
    }

    private Status drink(Context ctx, NpcEntity npc, ServerLevel level) {
        ThirstStat stat = TowntopiaThirst.stat(ctx.brain());
        if (!this.clipRunning) {
            if (stat.cio$thirst() >= TowntopiaThirst.TARGET || this.drinks >= MAX_DRINKS) {
                return Status.DONE;
            }
            // Only checked here; the water is taken when the drink is finished, so a drink cut short costs nothing.
            if (!this.canDraw(npc, level)) {
                LOGGER.info("[tt34] {} the {} at {} ran dry after {} drink(s)", npc.getNpcId(), this.kind, this.target,
                    this.drinks);
                return this.drinks > 0 ? Status.DONE : Status.FAILED;
            }
            npc.setItemSlot(EquipmentSlot.OFFHAND, TowntopiaWater.waterBottle());
            if (!npc.startEatAnimation()) {
                npc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                return Status.FAILED;
            }
            this.clipRunning = true;
            this.clipLeft = CLIP_TICKS;
        }
        if (!npc.isEating()) {
            return Status.FAILED;
        }
        npc.holdStillWhileEating();
        this.face(npc);
        if (--this.clipLeft > 0) {
            if (NpcEntity.isEatBiteTick(CLIP_TICKS - this.clipLeft)) {
                level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL,
                    0.5F, 0.9F + npc.getRandom().nextFloat() * 0.2F);
            }
            return Status.RUNNING;
        }
        this.clipRunning = false;
        npc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        if (!this.drawOne(npc, level)) {
            LOGGER.info("[tt34] {} the {} at {} ran dry during drink {}", npc.getNpcId(), this.kind, this.target,
                this.drinks + 1);
            return this.drinks > 0 ? Status.DONE : Status.FAILED;
        }
        this.drinks++;
        stat.cio$setThirst(stat.cio$thirst() + TowntopiaThirst.PER_DRINK);
        LOGGER.info("[tt34] {} drank from the {} -> thirst {}", npc.getNpcId(), this.kind, (int) stat.cio$thirst());
        return Status.RUNNING;
    }

    /** Whether the source still holds one drink, without taking it. */
    private boolean canDraw(NpcEntity npc, ServerLevel level) {
        return switch (this.kind) {
            case SINK -> this.target != null && TowntopiaWater.sinkMb(level, this.target) >= TowntopiaWater.DRINK_MB;
            case CAULDRON -> this.target != null && TowntopiaWater.cauldronMb(level, this.target) >= TowntopiaWater.DRINK_MB;
            case SOURCE -> this.target != null && TowntopiaWater.isWaterSource(level, this.target);
            case BOTTLE -> TowntopiaThirst.carriedBottleSlot(npc) >= 0;
        };
    }

    /** Takes one drink's worth from the source. */
    private boolean drawOne(NpcEntity npc, ServerLevel level) {
        return switch (this.kind) {
            case SINK -> this.target != null && TowntopiaWater.drawSink(level, this.target);
            case CAULDRON -> this.target != null && TowntopiaWater.drawCauldron(level, this.target);
            case SOURCE -> this.target != null && TowntopiaWater.isWaterSource(level, this.target);
            case BOTTLE -> this.useBottle(npc);
        };
    }

    private boolean useBottle(NpcEntity npc) {
        int slot = TowntopiaThirst.carriedBottleSlot(npc);
        if (slot < 0) {
            return false;
        }
        InventoryManager inv = npc.getInventory();
        if (!inv.reduceSlot(slot, 1)) {
            return false;
        }
        inv.addItem(new ItemStack(Items.GLASS_BOTTLE));
        return true;
    }

    @Override
    public void stop(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc != null && !this.ended) {
            LOGGER.info("[tt34] {} drinking cut short ({}, {} drink(s) done{})", npc.getNpcId(), this.phase, this.drinks,
                this.clipRunning ? ", one mid-sip lost" : "");
        }
        if (npc != null) {
            npc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            if (npc.isEating() || this.phase == Phase.DIP) {
                npc.setAnimation(VillagerAnimationState.IDLE);
            }
        }
    }

    private void enter(Phase next) {
        this.phase = next;
        this.ticks = 0;
    }

    private boolean near(NpcEntity npc) {
        return this.stand != null && npc.position().distanceToSqr(Vec3.atBottomCenterOf(this.stand)) <= 2.25;
    }

    private void face(NpcEntity npc) {
        if (this.target == null) {
            return;
        }
        Vec3 dir = Vec3.atCenterOf(this.target).subtract(npc.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.getLookControl().setLookAt(this.target.getX() + 0.5, this.target.getY() + 0.5, this.target.getZ() + 0.5, 30.0F, 30.0F);
    }
}
