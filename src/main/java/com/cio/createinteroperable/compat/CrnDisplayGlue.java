package com.cio.createinteroperable.compat;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * A Create Train Navigator Advanced Display inside a Super Glue region is
 * "contraption-ready" and exempt from CIO's power gate, the same as a display
 * already assembled onto a train or contraption &mdash; so a board built for a
 * train shows its text before, during and after assembly. Shared by the render
 * gate ({@code CrnDisplayRenderMixin}) and the Crayfish look-at label
 * ({@code CrnDisplayCrayfishMixin}). Lives outside the mixin package because a
 * mixin package may hold nothing but mixins.
 */
public final class CrnDisplayGlue {

    private CrnDisplayGlue() {
    }

    /** True while any Super Glue entity's region contains this display block. */
    public static boolean isGlued(BlockEntity be) {
        Level level = be.getLevel();
        if (level == null) {
            return false;
        }
        BlockPos pos = be.getBlockPos();
        return !level.getEntitiesOfClass(SuperGlueEntity.class, new AABB(pos), glue -> glue.contains(pos)).isEmpty();
    }
}
