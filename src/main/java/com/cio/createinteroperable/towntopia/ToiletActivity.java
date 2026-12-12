package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * A leisure visit to a Refurbished toilet (see {@link TowntopiaToilets}): walk to the tile in front of it, sit on it
 * with TownTopia's seat entity for a few seconds, stand up. The small wellbeing boost is paid when it stands up,
 * capped per in-game day.
 */
public final class ToiletActivity extends Activity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WALK_TIMEOUT = 300;

    private final BlockPos toilet;
    private final BlockPos stand;
    /** The Urban Decor Commercial variant: stand right up to it, no seat. */
    private final boolean standing;
    private int ticks;
    private int sitFor;
    private boolean seated;

    public ToiletActivity(BlockPos toilet, BlockPos stand, boolean standing) {
        this.standing = standing;
        this.toilet = toilet;
        this.stand = stand;
    }

    @Override
    public String name() {
        return "toilet";
    }

    @Override
    protected void start(Context ctx) {
        ctx.model().stopMoving();
        this.sitFor = this.standing ? 60 + ctx.npc().getRandom().nextInt(40) : 100 + ctx.npc().getRandom().nextInt(80);
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        if (npc == null || !npc.isAlive() || npc.isSleeping()) {
            return Status.FAILED;
        }
        this.ticks++;
        if (!this.seated) {
            boolean there = this.moveTo(ctx, this.stand, 0.55F)
                && npc.position().distanceToSqr(Vec3.atBottomCenterOf(this.stand)) <= 2.25;
            if (there) {
                this.resetMove();
                if (this.standing) {
                    this.stepUp(npc);
                } else if (!npc.sitOnChair(this.toilet)) {
                    LOGGER.info("[tt33] {} could not sit on the toilet at {}", npc.getNpcId(), this.toilet);
                    return Status.FAILED;
                }
                this.seated = true;
                this.ticks = 0;
            } else if (this.ticks > WALK_TIMEOUT || this.moveFailed(ctx, this.stand)) {
                return Status.FAILED;
            }
            return Status.RUNNING;
        }
        if (this.standing) {
            npc.getNavigation().stop();
            npc.setDeltaMovement(0.0, npc.getDeltaMovement().y, 0.0);
        } else if (!npc.isChairSeated()) {
            return Status.FAILED;
        }
        if (this.ticks < this.sitFor) {
            return Status.RUNNING;
        }
        if (!this.standing) {
            npc.standUpFromChair();
        }
        this.seated = false;
        int gained = TowntopiaToilets.reward(ctx.brain(), npc, level, this.toilet);
        LOGGER.info("[tt33] {} used the toilet at {} (+{} wellbeing, flush {} mB; -1 = no water)", npc.getNpcId(), this.toilet, gained,
            com.cio.createinteroperable.compat.TowntopiaWater.FLUSH_MB);
        return Status.DONE;
    }

    @Override
    public void stop(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc != null && this.seated && !this.standing && npc.isChairSeated()) {
            npc.standUpFromChair();
        }
    }

    /** Moves the villager to 0.2 block from the toilet face, looking at it. */
    private void stepUp(NpcEntity npc) {
        Vec3 center = Vec3.atCenterOf(this.toilet);
        Vec3 dir = new Vec3(npc.getX() - center.x, 0.0, npc.getZ() - center.z);
        if (dir.lengthSqr() > 1.0E-4) {
            dir = dir.normalize();
            npc.setPos(center.x + dir.x * 0.7, npc.getY(), center.z + dir.z * 0.7);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-(center.x - npc.getX()), center.z - npc.getZ()));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    static CompoundTag data(NpcEntity npc) {
        return npc.getPersistentData().getCompound("cio_tt_toilet");
    }
}
