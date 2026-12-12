package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.cee.CeeNodeExtents;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets a {@link CeeNodeExtents} block's wire-spool node outlines be boxes rather
 * than cubes. {@code WireApplyingBehaviour.tick} (client) asks a node's block for
 * {@code getNodeSize} and then draws {@code AABB.ofSize(centre, s, s, s)} &mdash; for
 * the selected node, the hovered node and its highlight. This notes the per-axis
 * size whenever that lookup hits a CIO block and swaps it into the next cube of
 * exactly that size. Every other cube (other blocks' nodes, CEE's own fixed-size
 * markers) is untouched, since each node lookup overwrites the note first.
 */
@Mixin(targets = "com.george_vi.electroenergetics.content.wire_spool.WireApplyingBehaviour")
public abstract class WireSpoolNodeBoxMixin {

    @Unique
    private static Vec3 createinteroperable$extents;
    @Unique
    private static double createinteroperable$cubeSize = -1;

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/george_vi/electroenergetics/foundation/device/ElectricalDeviceBlock;getNodeSize(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)F"))
    private static float createinteroperable$noteExtents(ElectricalDeviceBlock<?> block, Level level, BlockPos pos,
                                                         BlockState state, int id, Operation<Float> original) {
        float size = original.call(block, level, pos, state, id);
        createinteroperable$extents = block instanceof CeeNodeExtents e ? e.getNodeExtents(level, pos, state, id) : null;
        createinteroperable$cubeSize = size;
        return size;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;ofSize(Lnet/minecraft/world/phys/Vec3;DDD)Lnet/minecraft/world/phys/AABB;"))
    private static AABB createinteroperable$fitBox(Vec3 centre, double x, double y, double z, Operation<AABB> original) {
        Vec3 extents = createinteroperable$extents;
        if (extents != null && x == createinteroperable$cubeSize && y == x && z == x) {
            return original.call(centre, extents.x, extents.y, extents.z);
        }
        return original.call(centre, x, y, z);
    }
}
