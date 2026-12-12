package com.cio.createinteroperable.mixin.ccee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import com.george_vi.electroenergetics.devices.device.SimulatedDevice;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The two pins on the back of Let's Do Beachparty's Radio, Electro Energetics nodes carrying
 * CIO's inert {@link CIODevices#SIGNAL_NUB} device: {@link BeachpartyRadio#ANTENNA_NODE}, where a
 * wire to RX antennas (or dishes) attaches, and {@link BeachpartyRadio#SPEAKER_NODE}, where a
 * wire to speakers attaches. The radio receiver ({@code radio.receiver.ReceiverBlocks}) then
 * hears through those antennas as well as its own, so a radio indoors can use an antenna on the
 * roof, and plays on those speakers as on itself. The nodes are registered by
 * {@link BeachpartyRadioNodesMixin}, as CEE only does that for its own blocks. The pins are
 * added to the radio's shape: CEE finds a node from where the block's shape is hit, and
 * Beachparty's own box stops at the radio's back. Name-targeted:
 * nothing without Beachparty.
 */
@Mixin(targets = "net.satisfy.beachparty.core.block.RadioBlock")
abstract class BeachpartyRadioPinMixin implements ElectricalDeviceBlock<SimulatedDevice> {

    /** Beachparty's shape for each facing, with the pins: its shapes are fixed per facing, so cached by identity. */
    @Unique
    private static final Map<VoxelShape, VoxelShape> CIO$WITH_PIN = new IdentityHashMap<>();

    @Inject(method = "getShape", at = @At("RETURN"), cancellable = true, require = 0)
    private void cio$pinInShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                CallbackInfoReturnable<VoxelShape> cir) {
        VoxelShape base = cir.getReturnValue();
        if (base == null) {
            return;
        }
        VoxelShape shape;
        synchronized (CIO$WITH_PIN) {
            shape = CIO$WITH_PIN.computeIfAbsent(base, b -> Shapes.or(b,
                    Shapes.create(BeachpartyRadio.pinBox(state, BeachpartyRadio.ANTENNA_NODE)),
                    Shapes.create(BeachpartyRadio.pinBox(state, BeachpartyRadio.SPEAKER_NODE))));
        }
        cir.setReturnValue(shape);
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return Map.of(BeachpartyRadio.ANTENNA_NODE, BeachpartyRadio.pinNode(state, BeachpartyRadio.ANTENNA_NODE),
                BeachpartyRadio.SPEAKER_NODE, BeachpartyRadio.pinNode(state, BeachpartyRadio.SPEAKER_NODE));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return id == BeachpartyRadio.ANTENNA_NODE || id == BeachpartyRadio.SPEAKER_NODE ? BeachpartyRadio.pinNode(state, id) : null;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component(id == BeachpartyRadio.SPEAKER_NODE ? "radio_receiver.speaker_pin" : "radio_receiver.antenna_pin");
    }

    /** A pin is 1 px across. */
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
