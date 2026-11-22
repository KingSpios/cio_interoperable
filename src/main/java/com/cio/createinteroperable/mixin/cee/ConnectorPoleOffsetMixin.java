package com.cio.createinteroperable.mixin.cee;

import com.cio.createinteroperable.pole.PoleInsulators;
import com.george_vi.electroenergetics.content.connector.ConnectorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;

/**
 * Electro Energetics' Connector hung on a Utility Pole MID: its outline and wire
 * node follow the model onto the post (the model itself moves by the block
 * offset {@link PoleInsulators#install} gives its states). Inert anywhere else.
 */
@Mixin(ConnectorBlock.class)
public abstract class ConnectorPoleOffsetMixin {

    @Inject(method = "getShape", at = @At("RETURN"), cancellable = true)
    private void createinteroperable$shapeOnPole(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                                 CallbackInfoReturnable<VoxelShape> cir) {
        Vec3 offset = PoleInsulators.offset(state, level, pos);
        if (offset != Vec3.ZERO) {
            cir.setReturnValue(cir.getReturnValue().move(offset.x, offset.y, offset.z));
        }
    }

    @Inject(method = "getNodePositions", at = @At("RETURN"), cancellable = true)
    private void createinteroperable$nodesOnPole(Level level, BlockPos pos, BlockState state,
                                                 CallbackInfoReturnable<Map<Integer, Vec3>> cir) {
        if (PoleInsulators.offset(state, level, pos) == Vec3.ZERO) {
            return;
        }
        Map<Integer, Vec3> moved = new HashMap<>();
        cir.getReturnValue().forEach((id, node) -> moved.put(id, PoleInsulators.node(state, level, pos, node)));
        cir.setReturnValue(moved);
    }

    @Inject(method = "getNodePosition", at = @At("RETURN"), cancellable = true)
    private void createinteroperable$nodeOnPole(Level level, BlockPos pos, BlockState state, int id,
                                                CallbackInfoReturnable<Vec3> cir) {
        cir.setReturnValue(PoleInsulators.node(state, level, pos, cir.getReturnValue()));
    }
}
