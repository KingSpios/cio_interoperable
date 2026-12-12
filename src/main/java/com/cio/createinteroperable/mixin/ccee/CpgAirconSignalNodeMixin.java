package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.cpg.AirconMotorBottomBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;

/**
 * Gives the Power Grid Aircon Motor its middle "Signal/Controls" pin ({@link AirconMotorBottomInfo#SIGNAL_NODE}) as
 * an Electro Energetics node, same trick as {@code CpgPowerKitSignalNodeMixin} for the Power Kits: the PG block has
 * no CEE side at all, so the node carries only CIO's inert {@link CIODevices#SIGNAL_NUB} device, and is registered
 * by the block's computer link ({@code CceeLink}, as CEE only does that for its own blocks). Position matches the
 * CEE twin's own node ({@code pin_1_data} in the shared model), so both families cable from the same spot.
 */
@Mixin(AirconMotorBottomBlock.class)
abstract class CpgAirconSignalNodeMixin implements ElectricalDeviceBlock<SimulatedDevice> {

    /** NORTH-authored centre of {@code pin_1_data} ({@code aircon_motor/body.json}, x9-11/y0.9-2.9/z0-2), block units. */
    private static final Vec3 SIGNAL_NODE_NORTH = new Vec3(10.0 / 16.0, 1.9 / 16.0, 1.0 / 16.0);

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        if (cio$linked(state)) {
            return Map.of();
        }
        return Map.of(AirconMotorBottomInfo.SIGNAL_NODE, cio$signalNode(state));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == AirconMotorBottomInfo.SIGNAL_NODE && !cio$linked(state) ? cio$signalNode(state) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component("computer.aircon_signal_nub");
    }

    /** A 2x2 px nub, matching the model's own {@code pin_1_data} footprint. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 2.0F / 16;
    }

    @Override
    @SuppressWarnings("unchecked")
    public SimulatedDeviceType<SimulatedDevice> getDevice() {
        return (SimulatedDeviceType<SimulatedDevice>) (SimulatedDeviceType<?>) CIODevices.SIGNAL_NUB.get();
    }

    /** A follower motor of an HVAC line or stack has no pins at all. */
    @Unique
    private static boolean cio$linked(BlockState state) {
        return state.hasProperty(com.cio.createinteroperable.CIOProperties.AIRCON_LINKED)
                && state.getValue(com.cio.createinteroperable.CIOProperties.AIRCON_LINKED);
    }

    @Unique
    private static Vec3 cio$signalNode(BlockState state) {
        Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        return cio$rotateY(SIGNAL_NODE_NORTH, cio$angleDegrees(facing));
    }

    /** NORTH=0, EAST=90, SOUTH=180, WEST=270 - same convention {@code AirconMotorBottomBlock} itself uses. */
    private static int cio$angleDegrees(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** Rotates a block-local (0..1) offset about the block's own vertical center by a multiple of 90 degrees. */
    private static Vec3 cio$rotateY(Vec3 base, int angle) {
        double dx = base.x - 0.5, dz = base.z - 0.5;
        return switch (angle) {
            case 90 -> new Vec3(0.5 - dz, base.y, 0.5 + dx);
            case 180 -> new Vec3(0.5 - dx, base.y, 0.5 - dz);
            case 270 -> new Vec3(0.5 + dz, base.y, 0.5 - dx);
            default -> base;
        };
    }
}
