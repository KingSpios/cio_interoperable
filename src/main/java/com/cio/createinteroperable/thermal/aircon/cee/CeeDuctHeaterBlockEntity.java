package com.cio.createinteroperable.thermal.aircon.cee;

import com.cio.createinteroperable.thermal.aircon.DuctHeaterCore;
import com.cio.createinteroperable.thermal.aircon.DuctHeaterInfo;
import com.george_vi.electroenergetics.devices.device.DevicesSavedData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The Electro Energetics Duct Heater: loads its own nodes through {@link AirconCeeDevice} only while it is fed
 * independently; everything else is {@link DuctHeaterCore}.
 */
public class CeeDuctHeaterBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, DuctHeaterInfo {
    private final DuctHeaterCore core = new DuctHeaterCore(this);
    private AirconCeeDevice ceeDevice;

    public CeeDuctHeaterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public DuctHeaterCore core() {
        return core;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (ceeDevice == null || !ceeDevice.isValid()) {
            ceeDevice = DevicesSavedData.load(serverLevel).getDevice(worldPosition, AirconCeeDevice.class);
        }
        float sensed = 0f;
        if (ceeDevice != null) {
            ceeDevice.configure(core.drawsOwnPower(), core.ownResistance());
            sensed = (float) Math.abs(ceeDevice.getIntakePotentialDifference());
        }
        core.serverTick(serverLevel, worldPosition, sensed);
        if ((serverLevel.getGameTime() & 7) == 0) {
            notifyUpdate();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        core.addTooltip(tooltip, isPlayerSneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        core.write(tag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        core.read(tag);
    }
}
