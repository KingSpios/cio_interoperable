package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.computer.ComputerLinkBehaviour;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The CEE Rectifier's block entity: hosts its {@link RectifierState} (settings, readings,
 * goggles, sync) and finds its {@link RectifierDevice}, whose DC out is on Electro Energetics pins.
 */
public class RectifierBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, RectifierState.Host {
    private final RectifierState rectifier = new RectifierState(this, RectifierDevice.CEE_MAX_POWER);
    private RectifierDevice device;

    public RectifierBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(new ComputerLinkBehaviour(this));
    }

    @Override
    public RectifierState rectifier() {
        return rectifier;
    }

    @Override
    @Nullable
    public RectifierCore core(ServerLevel level) {
        if (device == null || !device.isValid()) {
            device = DevicesSavedData.load(level).getDevice(worldPosition, RectifierDevice.class);
        }
        return device == null ? null : device.core;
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
