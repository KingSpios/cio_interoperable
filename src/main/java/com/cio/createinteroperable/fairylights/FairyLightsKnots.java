package com.cio.createinteroperable.fairylights;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Fairy Lights' knot on a fence or pole is its entity {@code fairylights:fastener}, centred in the
 * block it is tied to; it exists only while strings hang from it. Found by entity type, so no
 * Fairy Lights class is named (works on server and client).
 */
public final class FairyLightsKnots {
    private static final ResourceLocation KNOT = ResourceLocation.fromNamespaceAndPath("fairylights", "fastener");

    private FairyLightsKnots() {
    }

    /**
     * The BASE of the Utility Pole column {@code pos} is part of (walking down through pole blocks),
     * whose two top nubs are the column's streetlighting pins; null if {@code pos} is no pole or the
     * column has no BASE within reach.
     */
    @org.jetbrains.annotations.Nullable
    public static BlockPos columnBase(Level level, BlockPos pos) {
        BlockPos at = pos;
        for (int i = 0; i < 64 && level.isLoaded(at); i++) {
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
            if (!(state.getBlock() instanceof com.cio.createinteroperable.pole.UtilityPoleBlock<?>)) {
                return null;
            }
            if (state.getValue(com.cio.createinteroperable.pole.UtilityPoleBlock.SEGMENT) == com.cio.createinteroperable.pole.UtilityPoleSegment.BASE) {
                return at.immutable();
            }
            at = at.below();
        }
        return null;
    }

    public static boolean hasKnot(Level level, BlockPos pos) {
        return !level.getEntities((Entity) null, new AABB(pos),
                e -> e.blockPosition().equals(pos) && KNOT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()))).isEmpty();
    }
}
