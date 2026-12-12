package com.cio.createinteroperable.thermal.aircon.cee;

import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;

/**
 * Re-registers an Aircon Motor's Electro Energetics nodes after its state changed (CEE motor, or the PG motor's data
 * pin added by a mixin): a follower reports none, so CEE drops its nodes and every wire on them. Only called behind
 * {@code Mods.ELECTRO_ENERGETICS.present()}.
 */
public final class AirconCeeNodes {
    private AirconCeeNodes() {
    }

    public static void refresh(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ElectricalDeviceBlock<?> device) {
            InfrastructureSavedData.load(level).registerOrUpdateNodes(pos, new ArrayList<>(device.getNodePositions(level, pos, state).keySet()));
        }
    }
}
