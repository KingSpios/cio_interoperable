package com.cio.createinteroperable.bridge;

import com.cio.createinteroperable.inverter.cee.CouplingRectifierDevice;
import com.cio.createinteroperable.inverter.cee.RectifierCore;
import com.cio.createinteroperable.inverter.cee.RectifierState;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.sim.node.ProvidedVoltageSourceCoupling;

import java.util.List;

/**
 * Functional half of {@link CouplingRectifierBlock}: the CEE Rectifier's settings, readings,
 * panel and goggles ({@link RectifierState}) over a {@link CouplingRectifierDevice}, with the DC
 * output a Power Grid voltage source across DC+ / DC-.
 *
 * <p>Each Power Grid tick the source takes the rectifier core's EMF (behind its 0.05 ohm, open
 * when the rectifier is off), and the volts across the terminals and the watts delivered go back
 * to the core, which sizes the Electro Energetics side's load from them a tick later. So the
 * three-phase grid supplies what the Power Grid side uses, plus the rectifier's losses.</p>
 */
public class CouplingRectifierBlockEntity extends ElectricBlockEntity implements IHaveGoggleInformation, RectifierState.Host {
    private static final float OPEN = 1.0e6f;

    private final RectifierState rectifier = new RectifierState(this, CouplingRectifierDevice.MAX_POWER);
    private CouplingRectifierDevice device;
    private ProvidedVoltageSourceCoupling output;

    public CouplingRectifierBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public RectifierState rectifier() {
        return rectifier;
    }

    @Override
    @Nullable
    public RectifierCore core(ServerLevel level) {
        if (device == null || !device.isValid()) {
            device = DevicesSavedData.load(level).getDevice(worldPosition, CouplingRectifierDevice.class);
        }
        return device == null ? null : device.core;
    }

    @Override
    public void buildCircuit(CircuitBuilder builder) {
        builder.setTerminalCount(2);
        output = builder.addInternalNode(ProvidedVoltageSourceCoupling.class, builder.terminalNode(0), builder.terminalNode(1), OPEN);
        output.setVoltageProvider(() -> device != null && device.core.outputOn() ? device.core.emf() : 0.0);
        output.setResistanceProvider(() -> device != null && device.core.outputOn() ? (float) RectifierCore.R_SOURCE : OPEN);
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (!(level instanceof ServerLevel server) || output == null) {
            return;
        }
        if (core(server) == null) {
            return;
        }
        double volts = output.getPositive().getVoltage() - output.getNegative().getVoltage();
        double amps = Math.abs(output.getCurrent());
        device.powerGridVolts = Double.isFinite(volts) ? volts : 0;
        device.core.reportDeliveredWatts(device.core.outputOn() && Double.isFinite(amps) ? Math.max(0, volts) * amps : 0);
    }

    @Override
    public void tick() {
        super.tick();
        rectifier.tick();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return rectifier.addToGoggleTooltip(tooltip, isPlayerSneaking);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        rectifier.read(tag, clientPacket);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        rectifier.write(tag, clientPacket);
    }
}
