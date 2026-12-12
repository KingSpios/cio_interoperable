package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.urbandecor.UrbanSpeaker;
import com.george_vi.electroenergetics.devices.device.SimulatedDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Map;

/**
 * The pin on the back of Urban Decor's speaker: one Electro Energetics node,
 * {@link UrbanSpeaker#PIN_NODE}, carrying CIO's inert {@link CIODevices#SIGNAL_NUB} device,
 * where a CEE wire from a radio's speaker pin attaches ({@code radio.receiver.ReceiverBlocks}).
 * The speaker is a full block, so its own shape already covers the pin. The node is registered
 * by {@link UrbanSpeakerNodesMixin}. Name-targeted: nothing without Urban Decor.
 */
@Mixin(targets = "net.yirmiri.urban_decor.common.block.SpeakerBlock")
abstract class UrbanSpeakerPinMixin implements ElectricalDeviceBlock<SimulatedDevice> {

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(UrbanSpeaker.PIN_NODE, UrbanSpeaker.pinNode(state));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == UrbanSpeaker.PIN_NODE ? UrbanSpeaker.pinNode(state) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component("urban_speaker.pin");
    }

    /** The pin is 1 px across. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 1.0F / 16;
    }

    @Override
    @SuppressWarnings("unchecked")
    public SimulatedDeviceType<SimulatedDevice> getDevice() {
        return (SimulatedDeviceType<SimulatedDevice>) (SimulatedDeviceType<?>) CIODevices.SIGNAL_NUB.get();
    }
}
