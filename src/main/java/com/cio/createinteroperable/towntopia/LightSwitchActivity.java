package com.cio.createinteroperable.towntopia;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.cio.createinteroperable.compat.TowntopiaHouseLights;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * A resident works their house's light switches, one after the other.
 *
 * <p><b>Lights on</b> ({@link #on}: home dark, on arrival or later; each switch at most once per trip):</p>
 * <ol>
 *   <li>NOTICE (1.5 s): looks around, shows the "dark" thought.</li>
 *   <li>WALK: to the room tile nearest the switch (gives up after 15 s or a failed route).</li>
 *   <li>FACE (0.6 s): turns to the switch.</li>
 *   <li>PRESS (1 s): reaches up; the switch is used at 0.4 s (its own click sound).</li>
 *   <li>RESULT (1.25 s later): "aha" (villager yes) if the switch is on and either the house got brighter or the
 *       switch reports network power (Refurbished / Iden; PG LV and CEE Cut Off switches have no such flag, so
 *       only the light counts for them), else a complaint (villager no) and a shrug.</li>
 *   <li>SETTLE (2 s): re-scans the house. Lit: +10 wellbeing (once a day), the lightning-bolt thought and the
 *       LIGHTS memory, done. Still dark: the next switch, or the dark thought again when none are left.</li>
 * </ol>
 *
 * <p><b>Lights off</b> ({@link #off}: the last thing before leaving for work or an outing): the switches that are
 * on, farthest from the door first, WALK / FACE / PRESS each with a short pause between, no reactions; then the
 * tried list is cleared (a new trip) and the outing it interrupted is handed back to the brain.</p>
 */
public final class LightSwitchActivity extends Activity {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int NOTICE_TICKS = 30;
    private static final int OFF_NOTICE_TICKS = 6;
    private static final int WALK_TIMEOUT = 300;
    private static final int FACE_TICKS = 12;
    private static final int PRESS_AT = 8;
    private static final int PRESS_TICKS = 20;
    private static final int RESULT_TICKS = 25;
    private static final int SETTLE_TICKS = 40;
    private static final int OFF_PAUSE_TICKS = 10;
    private static final float WALK_SPEED = 0.5F;

    private enum Phase { NOTICE, WALK, FACE, PRESS, RESULT, SETTLE }

    private final Building house;
    private final Deque<BlockPos> switches;
    private final boolean turningOff;
    /** Lights-off only: the outing to resume afterwards. */
    @Nullable
    private final Activity after;
    private Phase phase = Phase.NOTICE;
    private int ticks;
    /** Dark tiles just before the flip; PG / CEE switches count as working when this drops. */
    private int darkBefore;
    @Nullable
    private BlockPos target;
    @Nullable
    private BlockPos stand;
    private boolean handedBack;

    private LightSwitchActivity(Building house, List<BlockPos> switches, boolean turningOff, @Nullable Activity after) {
        this.house = house;
        this.switches = new ArrayDeque<>(switches);
        this.turningOff = turningOff;
        this.after = after;
    }

    /** Turn the lights on: {@code switches} nearest first, all currently off. */
    public static LightSwitchActivity on(Building house, List<BlockPos> switches) {
        return new LightSwitchActivity(house, switches, false, null);
    }

    /** Turn the lights off on the way out, then resume {@code after}. */
    public static LightSwitchActivity off(Building house, List<BlockPos> switches, Activity after) {
        return new LightSwitchActivity(house, switches, true, after);
    }

    public boolean isTurningOff() {
        return this.turningOff;
    }

    @Override
    public String name() {
        return this.turningOff ? "LIGHTS_OFF" : "LIGHTS";
    }

    @Override
    protected void start(Context ctx) {
        LOGGER.info("[tt33] {} {} started: {} switch(es) {}", ctx.npc().getNpcId(), this.name(), this.switches.size(),
            this.switches);
        ctx.model().stopMoving();
        if (!this.turningOff) {
            ctx.npc().setAnimation(VillagerAnimationState.LOOK_AROUND);
            TowntopiaLights.showDark(ctx);
        }
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (npc == null || !npc.isAlive() || npc.isSleeping() || !this.house.isValid()) {
            LOGGER.info("[tt33] {} gave up: {}", this.name(), npc == null || !npc.isAlive() ? "gone"
                : npc.isSleeping() ? "asleep" : "house no longer valid");
            return this.finish(ctx, Status.FAILED);
        }
        this.ticks++;
        switch (this.phase) {
            case NOTICE -> {
                if (this.ticks >= (this.turningOff ? OFF_NOTICE_TICKS : NOTICE_TICKS)) {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    return this.nextSwitch(ctx);
                }
            }
            case WALK -> {
                if (this.moveTo(ctx, this.stand, WALK_SPEED) && this.near(npc)) {
                    this.enter(Phase.FACE);
                } else if (this.ticks > WALK_TIMEOUT || this.moveFailed(ctx, this.stand)) {
                    LOGGER.info("[tt33] {} {} could not reach {} (stand {}), skipping it", npc.getNpcId(), this.name(),
                        this.target, this.stand);
                    if (!this.turningOff) {
                        TowntopiaHouseLights.markTried(npc, level, this.target);
                    }
                    return this.nextSwitch(ctx);
                }
            }
            case FACE -> {
                face(npc, this.target);
                if (this.ticks >= FACE_TICKS) {
                    npc.setAnimation(VillagerAnimationState.PICK_HIGH);
                    this.enter(Phase.PRESS);
                }
            }
            case PRESS -> {
                face(npc, this.target);
                if (this.ticks == PRESS_AT) {
                    boolean wanted = !this.turningOff;
                    if (TowntopiaHouseLights.isOn(level.getBlockState(this.target)) != wanted) {
                        this.darkBefore = TowntopiaHouseLights.darkTiles(level, this.house.getNavMeshBlocks());
                        if (!this.turningOff) {
                            TowntopiaHouseLights.markTried(npc, level, this.target);
                        }
                        TowntopiaHouseLights.use(level, this.target, npc);
                        LOGGER.info("[tt33] {} {} pressed {} -> now {}", npc.getNpcId(), this.name(), this.target,
                            TowntopiaHouseLights.isOn(level.getBlockState(this.target)) ? "on" : "off");
                    }
                }
                if (this.ticks >= PRESS_TICKS) {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    // Lights off: a short pause, then straight on to the next switch (no reaction).
                    this.enter(this.turningOff ? Phase.SETTLE : Phase.RESULT);
                }
            }
            case RESULT -> {
                if (this.ticks >= RESULT_TICKS) {
                    BlockState now = level.getBlockState(this.target);
                    boolean brighter = TowntopiaHouseLights.darkTiles(level, this.house.getNavMeshBlocks()) < this.darkBefore;
                    boolean works = TowntopiaHouseLights.isOn(now) && (brighter
                        || TowntopiaHouseLights.reportsPower(now) && TowntopiaHouseLights.isPowered(level, this.target));
                    LOGGER.info("[tt33] {} result at {}: on={} brighter={} powered={} -> {}", npc.getNpcId(), this.target,
                        TowntopiaHouseLights.isOn(now), brighter, TowntopiaHouseLights.isPowered(level, this.target),
                        works ? "aha" : "complaint");
                    level.playSound(null, npc.getX(), npc.getY(), npc.getZ(),
                        works ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
                    if (!works) {
                        npc.setAnimation(VillagerAnimationState.SHRUG);
                    }
                    this.enter(Phase.SETTLE);
                }
            }
            case SETTLE -> {
                if (this.turningOff) {
                    if (this.ticks >= OFF_PAUSE_TICKS) {
                        return this.nextSwitch(ctx);
                    }
                } else if (this.ticks >= SETTLE_TICKS) {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    if (TowntopiaHouseLights.darkTiles(level, this.house.getNavMeshBlocks()) == 0) {
                        LOGGER.info("[tt33] {} house lit: reward", npc.getNpcId());
                        TowntopiaLights.reward(ctx);
                        return Status.DONE;
                    }
                    return this.nextSwitch(ctx);
                }
            }
        }
        return Status.RUNNING;
    }

    @Override
    public void stop(Context ctx) {
        LOGGER.info("[tt33] {} stopped (phase {})", this.name(), this.phase);
        if (ctx.npc() != null) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
    }

    /** Picks the next switch that still needs flipping and has a tile to stand on; finishes when none are left. */
    private Status nextSwitch(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        Set<BlockPos> room = this.house.getNavMeshBlocks();
        while (!this.switches.isEmpty()) {
            BlockPos next = this.switches.poll();
            BlockState state = level.getBlockState(next);
            if (!TowntopiaHouseLights.isSwitch(state)) {
                continue;
            }
            if (this.turningOff) {
                if (!TowntopiaHouseLights.isOn(state)) {
                    continue;
                }
            } else {
                if (TowntopiaHouseLights.triedToday(npc, level, next)) {
                    continue;
                }
                if (TowntopiaHouseLights.isOn(state)) {
                    TowntopiaHouseLights.markTried(npc, level, next);
                    continue;
                }
            }
            BlockPos spot = standFor(room, next);
            if (spot == null) {
                LOGGER.info("[tt33] {} {} no room tile to stand at for {}, skipping it", npc.getNpcId(), this.name(), next);
                if (!this.turningOff) {
                    TowntopiaHouseLights.markTried(npc, level, next);
                }
                continue;
            }
            this.target = next;
            this.stand = spot;
            LOGGER.info("[tt33] {} {} walking to {} (stand {})", npc.getNpcId(), this.name(), next, spot);
            this.resetMove();
            this.enter(Phase.WALK);
            return Status.RUNNING;
        }
        LOGGER.info("[tt33] {} {} done, no switches left", npc.getNpcId(), this.name());
        if (!this.turningOff) {
            TowntopiaLights.showDark(ctx);
        }
        return this.finish(ctx, Status.DONE);
    }

    /** Lights off: forget the trip's tried switches and hand the interrupted outing back (once). */
    private Status finish(Context ctx, Status status) {
        if (this.turningOff && !this.handedBack) {
            this.handedBack = true;
            if (ctx.npc() != null) {
                TowntopiaHouseLights.clearTried(ctx.npc(), ctx.level());
            }
            if (this.after != null) {
                ctx.brain().forceActivity(this.after);
            }
        }
        return status;
    }

    private void enter(Phase next) {
        this.phase = next;
        this.ticks = 0;
    }

    private boolean near(NpcEntity npc) {
        return this.stand != null && npc.position().distanceToSqr(Vec3.atBottomCenterOf(this.stand)) <= 2.25;
    }

    /** The room tile (feet height) closest to the switch, within 2.5 blocks across and 1 below to 3 above. */
    @Nullable
    private static BlockPos standFor(Set<BlockPos> room, BlockPos sw) {
        BlockPos best = null;
        double bestDist = 6.25;
        for (BlockPos tile : room) {
            int dy = sw.getY() - tile.getY();
            if (dy < -1 || dy > 3) {
                continue;
            }
            double dx = tile.getX() - sw.getX();
            double dz = tile.getZ() - sw.getZ();
            double d = dx * dx + dz * dz;
            if (d > 0 && d <= bestDist) {
                bestDist = d;
                best = tile;
            }
        }
        return best;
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
