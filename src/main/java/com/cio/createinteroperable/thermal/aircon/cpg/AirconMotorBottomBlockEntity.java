package com.cio.createinteroperable.thermal.aircon.cpg;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.sim.SwitchedWire;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.utility.sound.SoundScapes;

import java.util.List;

/**
 * The Power Grid Aircon Motor: a switched load resistor across 2 terminals whose resistance follows what the
 * programmed settings ask for ({@link AirconMotorUnit#watts()} at the supply voltage chosen on the screen). Every
 * rule that is not wiring (the dial, Auto mode, the cold/hot/water tanks, wrong-voltage damage, smoke) lives in the
 * {@link AirconMotorUnit} it holds, shared with the Electro Energetics twin.
 */
public class AirconMotorBottomBlockEntity extends ElectricBlockEntity
        implements IHaveGoggleInformation, AirconMotorBottomInfo {
    /** Made lazily: Power Grid builds the circuit (which reads the resistance) from inside the super constructor. */
    private AirconMotorUnit unit;

    private SwitchedWire loadSwitch;
    private IElectricNode positiveTerminal, negativeTerminal;

    public AirconMotorBottomBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        unit();
    }

    @Override
    public AirconMotorUnit unit() {
        if (unit == null) {
            unit = new AirconMotorUnit(this, getBlockState().getBlock() instanceof AirconMotorBottomBlock b ? b.defaultVoltageIndex() : 0);
        }
        return unit;
    }

    @Override
    public void buildCircuit(CircuitBuilder builder) {
        builder.setTerminalCount(2);
        positiveTerminal = builder.terminalNode(AirconMotorBottomBlock.POSITIVE_TERMINAL);
        negativeTerminal = builder.terminalNode(AirconMotorBottomBlock.NEGATIVE_TERMINAL);
        loadSwitch = builder.connectSwitch(unit().resistance(), positiveTerminal, negativeTerminal, true);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    @Override
    public void electricalTick() {
        super.electricalTick();
        if (loadSwitch == null || level == null) {
            return;
        }
        // Server and client both: the client's copy is synced, so the fan and the screen follow it.
        loadSwitch.setState(unit().drawsPower());
        if (unit().drawsPower()) {
            loadSwitch.setResistance(unit().resistance());
        }
        float sensed = (float) Math.abs(positiveTerminal.getVoltage() - negativeTerminal.getVoltage());
        if (level instanceof ServerLevel serverLevel) {
            if (unit().serverTick(serverLevel, worldPosition, sensed)) {
                return;
            }
            if ((level.getGameTime() & 3) == 0) {
                notifyUpdate();
            }
        }
        unit().tickFan(); // both sides: the air current; on the client its particles and Create's fan sound
    }

    @Override
    public void tickAudio() {
        float volume = unit().humVolume();
        if (volume > 0f) {
            SoundScapes.play(SoundScapes.AmbienceGroup.HUM, worldPosition, unit().humPitch(), volume);
        }
    }

    @Nullable
    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return getBlockState().getBlock() instanceof AirconMotorBottomBlock ? unit().fluidHandler(side) : null;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        unit().addTooltip(tooltip, "thermal.motor_title.cpg", true);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        unit().write(tag, registries);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        unit().read(tag, registries);
    }
}
