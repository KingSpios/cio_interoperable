package com.cio.createinteroperable.pole.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.pole.UtilityPoleArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * The Electro Energetics extended arm: its pins are CEE nodes 0..2 of its own
 * block (see {@link CeeUtilityPoleBlock} for the device and the wire cleanup).
 */
public class CeeUtilityPoleArmBlock extends UtilityPoleArmBlock implements ElectricalDeviceBlock<CeeUtilityPoleDevice> {

    public CeeUtilityPoleArmBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean isConnector(ItemStack stack) {
        return CeeUtilityPoleBlock.isCeeConnector(stack);
    }

    @Override
    protected ItemStack connectorItem() {
        return new ItemStack(BuiltInRegistries.ITEM.get(CeeUtilityPoleBlock.CEE_CONNECTOR));
    }

    @Override
    protected void syncNodes(ServerLevel level, BlockPos pos, BlockState state) {
        ensureNodesExist(level, pos, state);
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<CeeUtilityPoleDevice> getDevice() {
        return CIODevices.UTILITY_POLE.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        return UtilityPoleNodes.arm(state.getValue(FACING), state.getValue(PINS));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return UtilityPoleNodes.arm(state.getValue(FACING), state.getValue(PINS), id);
    }

    @Override
    public boolean canSelfConnect(Level level, BlockPos pos, BlockState state, int id1, int id2) {
        return true;
    }

    /** Numbered along the whole arm: the pole mount's own pin is 1. */
    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return Lang.component("utility_pole.node.extended_arm", id + 2);
    }

    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 0.125F;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl && player.isCreative()) {
            CeeUtilityPoleBlock.removeConnections(sl, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        removeWiresByPlayer(context.getPlayer(), context.getLevel(), context.getClickedPos());
        return super.onSneakWrenched(state, context);
    }
}
