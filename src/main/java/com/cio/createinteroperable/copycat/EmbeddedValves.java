package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.CreateInteroperable;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import com.simibubi.create.content.fluids.pipes.valve.FluidValveBlock;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.crank.ValveHandleBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Placing a Create Valve Handle on the side of a straight Copycat Encased Pipe
 * turns that pipe into an {@link EmbeddedFluidValveBlock}.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class EmbeddedValves {
    private EmbeddedValves() {
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        BlockState placed = event.getPlacedBlock();
        if (!(event.getLevel() instanceof Level level) || level.isClientSide
                || !(placed.getBlock() instanceof ValveHandleBlock)) {
            return;
        }
        // The handle's FACING points away from the block it sits on.
        Direction facing = placed.getValue(DirectionalKineticBlock.FACING);
        BlockPos pipePos = event.getPos().relative(facing.getOpposite());
        BlockState pipe = level.getBlockState(pipePos);
        if (!pipe.is(CIOBlocks.COPYCAT_ENCASED_PIPE.get())
                || !(level.getBlockEntity(pipePos) instanceof CopycatEncasedPipeBlockEntity casing)) {
            return;
        }
        Direction.Axis pipeAxis = straightAxis(pipe);
        if (pipeAxis == null || pipeAxis == facing.getAxis()) {
            return;
        }
        BlockState valve = valveState(pipeAxis, facing.getAxis());
        if (valve == null) {
            return;
        }
        // Read before the block entity is replaced.
        var kind = casing.pipe();
        var material = casing.material();
        var consumed = casing.consumedItem();
        FluidTransportBehaviour.cacheFlows(level, pipePos);
        level.setBlockAndUpdate(pipePos, valve);
        FluidTransportBehaviour.loadFlows(level, pipePos);
        if (level.getBlockEntity(pipePos) instanceof EmbeddedFluidValveBlockEntity entity) {
            entity.adopt(kind, material, consumed);
        }
    }

    /** The axis of a casing with exactly two connections, opposite each other; null otherwise. */
    @Nullable
    private static Direction.Axis straightAxis(BlockState pipe) {
        Direction.Axis axis = null;
        int open = 0;
        for (Direction side : Direction.values()) {
            if (pipe.getValue(EncasedPipeBlock.FACING_TO_PROPERTY_MAP.get(side))) {
                open++;
                if (axis != null && axis != side.getAxis()) {
                    return null;
                }
                axis = side.getAxis();
            }
        }
        return open == 2 ? axis : null;
    }

    /** The closed valve whose pipe runs along {@code pipeAxis} and whose shaft along {@code shaftAxis}. */
    @Nullable
    private static BlockState valveState(Direction.Axis pipeAxis, Direction.Axis shaftAxis) {
        Direction.Axis third = null;
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (axis != pipeAxis && axis != shaftAxis) {
                third = axis;
            }
        }
        if (third == null) {
            return null;
        }
        EmbeddedFluidValveBlock block = CIOBlocks.EMBEDDED_FLUID_VALVE.get();
        Direction facing = Direction.fromAxisAndDirection(third, Direction.AxisDirection.POSITIVE);
        for (boolean alongFirst : new boolean[]{true, false}) {
            BlockState state = block.defaultBlockState()
                    .setValue(DirectionalKineticBlock.FACING, facing)
                    .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, alongFirst)
                    .setValue(FluidValveBlock.ENABLED, false);
            if (FluidValveBlock.getPipeAxis(state) == pipeAxis && block.getRotationAxis(state) == shaftAxis) {
                return state;
            }
        }
        return null;
    }
}
