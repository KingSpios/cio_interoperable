package com.cio.createinteroperable.thermal.aircon.cpg;

import com.cio.createinteroperable.thermal.aircon.DuctHeaterCore;
import com.cio.createinteroperable.thermal.aircon.DuctHeaterInfo;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;

import java.util.List;

/**
 * The Power Grid Duct Heater: a switched load across its two pins, connected only while it is fed independently
 * (a motor-fed heater is billed on the motor's own load). Everything else is {@link DuctHeaterCore}.
 */
public class DuctHeaterBlockEntity extends ElectricBlockEntity implements IHaveGoggleInformation, DuctHeaterInfo {
    /** Made lazily: Power Grid builds the circuit from inside the super constructor. */
    private DuctHeaterCore core;
    private SwitchedWire loadSwitch;
    private IElectricNode positiveTerminal, negativeTerminal;

    public DuctHeaterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        core();
    }

    @Override
    public DuctHeaterCore core() {
        if (core == null) {
            core = new DuctHeaterCore(this);
        }
        return core;
    }

    @Override
    public void buildCircuit(CircuitBuilder builder) {
        builder.setTerminalCount(2);
        positiveTerminal = builder.terminalNode(DuctHeaterBlock.POSITIVE_TERMINAL);
        negativeTerminal = builder.terminalNode(DuctHeaterBlock.NEGATIVE_TERMINAL);
        loadSwitch = builder.connectSwitch(core().ownResistance(), positiveTerminal, negativeTerminal, false);
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (loadSwitch == null || level == null) {
            return;
        }
        loadSwitch.setState(core().drawsOwnPower());
        if (core().drawsOwnPower()) {
            loadSwitch.setResistance(core().ownResistance());
        }
        if (level instanceof ServerLevel serverLevel) {
            float sensed = (float) Math.abs(positiveTerminal.getVoltage() - negativeTerminal.getVoltage());
            core().serverTick(serverLevel, worldPosition, sensed);
            if ((level.getGameTime() & 7) == 0) {
                notifyUpdate();
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        core().addTooltip(tooltip, isPlayerSneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        core().write(tag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        core().read(tag);
    }
}
