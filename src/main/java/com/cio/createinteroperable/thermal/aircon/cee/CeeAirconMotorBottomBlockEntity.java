package com.cio.createinteroperable.thermal.aircon.cee;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;
import com.cio.createinteroperable.thermal.aircon.AirconMotorUnit;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Electro Energetics Aircon Motor: the twin of the Power Grid one. All behaviour is in the shared
 * {@link AirconMotorUnit}; this class only drives the load through {@link AirconCeeDevice} and reads the voltage back.
 * It extends Create's {@link SmartBlockEntity}, with no Power Grid type anywhere in its hierarchy.
 */
public class CeeAirconMotorBottomBlockEntity extends SmartBlockEntity
        implements IHaveGoggleInformation, AirconMotorBottomInfo {
    private final AirconMotorUnit unit;
    private AirconCeeDevice ceeDevice;

    public CeeAirconMotorBottomBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.unit = new AirconMotorUnit(this, state.getBlock() instanceof CeeAirconMotorBottomBlock b ? b.defaultVoltageIndex() : 0);
    }

    @Override
    public AirconMotorUnit unit() {
        return unit;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) {
            return;
        }
        if (level.isClientSide) {
            tickAudio();
            unit.tickFan(); // the air current's particles and Create's fan sound
        } else if (level instanceof ServerLevel serverLevel) {
            serverTick(serverLevel);
        }
    }

    private void serverTick(ServerLevel serverLevel) {
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(serverLevel).getDevice(worldPosition, AirconCeeDevice.class);
        }
        float sensed = 0f;
        if (ceeDevice != null) {
            ceeDevice.configure(unit.drawsPower(), unit.resistance());
            sensed = (float) Math.abs(ceeDevice.getIntakePotentialDifference());
        }
        if (unit.serverTick(serverLevel, worldPosition, sensed)) {
            return;
        }
        unit.tickFan();
        if ((serverLevel.getGameTime() & 3) == 0) {
            notifyUpdate();
        }
    }

    /** Power Grid's sound-scape is off limits here, so the hum is a quiet vanilla loop stand-in. */
    public void tickAudio() {
        float volume = unit.humVolume();
        if (level == null || !level.isClientSide || volume <= 0f) {
            return;
        }
        level.playLocalSound(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5,
                SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, volume, unit.humPitch() * 0.8f, false);
    }

    @Nullable
    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return getBlockState().getBlock() instanceof CeeAirconMotorBottomBlock ? unit.fluidHandler(side) : null;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        unit.addTooltip(tooltip, "thermal.motor_title.cee", true);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        unit.write(tag, registries);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        unit.read(tag, registries);
    }
}
