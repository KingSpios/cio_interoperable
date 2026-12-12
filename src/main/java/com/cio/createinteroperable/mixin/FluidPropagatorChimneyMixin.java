package com.cio.createinteroperable.mixin;

import com.cio.createinteroperable.thermal.climate.ClimatePlugs;
import com.simibubi.create.content.fluids.FluidPropagator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes Create's "does this neighbour take fluid?" ({@code FluidPropagator#hasFluidCapability}) safe to call while
 * chunk meshes are built on worker threads.
 *
 * <p>Pipe models (Create's own, Create Encased's {@code EncasedPipeAttachmentModel}) ask it while Sodium meshes a
 * chunk, passing the mesher's snapshot of the world. Create takes the block entity from that snapshot but then calls
 * {@code getCapability} on the REAL level with only a position, and NeoForge then reads the block and, for any block
 * with a capability provider, fetches its block entity from the real level, on the worker thread. If the main thread
 * is placing or replacing that block entity at the same moment (a copycat applied to a pipe, a chimney or machine next
 * to it changing), the worker creates a second one and removing the first throws "Cannot request ModelData refresh
 * outside the owning thread" (crash 2026-11-05: copycat on a pipe network attached to an Advanced Chimneys chimney).
 * Any block with a fluid capability can be the neighbour: CIO's radiators, venters, motors, outlets, copycat casings,
 * Urban Decor / Let's Do fixtures, Create's own tanks, other mods' machines.</p>
 *
 * <p>The same question is answered here with the block state AND block entity both taken from the given view, so
 * NeoForge never reads the real level: on the main thread the view is the level itself (nothing changes); on a worker
 * it is the snapshot. Advanced Chimneys chimneys (which take piped steam on every face, {@code thermal.ChimneySteam})
 * are answered from the block alone. Electro Energetics also patches {@code FluidPropagator}, but only
 * {@code propagateChangedPipe}, so replacing this method's body does not skip it.</p>
 *
 * <p>Still outside CIO's reach: a provider that itself looks something up in the real level (a multiblock tank asking
 * for its controller block entity) can still do so from the worker thread.</p>
 */
@Mixin(value = FluidPropagator.class, remap = false)
public abstract class FluidPropagatorChimneyMixin {
    @Inject(method = "hasFluidCapability", at = @At("HEAD"), cancellable = true)
    private static void createinteroperable$fromTheGivenView(BlockGetter world, BlockPos pos, Direction side,
                                                            CallbackInfoReturnable<Boolean> cir) {
        BlockState state = world.getBlockState(pos);
        if (ClimatePlugs.isAdvancedChimney(state.getBlock())) {
            cir.setReturnValue(true);
            return;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        Level level = blockEntity == null ? null : blockEntity.getLevel();
        if (level == null) {
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(level.getCapability(Capabilities.FluidHandler.BLOCK, blockEntity.getBlockPos(), state,
                blockEntity, side) != null);
    }
}
