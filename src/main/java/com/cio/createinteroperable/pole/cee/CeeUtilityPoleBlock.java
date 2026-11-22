package com.cio.createinteroperable.pole.cee;

import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.pole.UtilityPoleArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleBlockEntity;
import com.cio.createinteroperable.pole.UtilityPoleLayout;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.pole.UtilityPoleRisers;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.device.ElectricalDeviceBlock;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Electro Energetics Utility Pole: CEE's own Connector is what fits the
 * pins, and every pin is a node of its own ({@link CeeUtilityPoleDevice}: pins
 * only join through the wires run between them, including jumpers between pins
 * of the same pole, except for the BASE junction box's own links).
 * Being an {@link ElectricalDeviceBlock}, CEE creates and removes the device
 * itself; the lifecycle bits of CEE's SimpleElectricalDeviceBlock that this
 * fence-based block can't inherit are copied here.
 */
public class CeeUtilityPoleBlock extends UtilityPoleBlock<UtilityPoleBlockEntity> implements ElectricalDeviceBlock<CeeUtilityPoleDevice> {
    /** CEE's single Connector; by id, as CEE's BlockEntry needs Registrate on the compile classpath. */
    static final ResourceLocation CEE_CONNECTOR = ResourceLocation.fromNamespaceAndPath("electroenergetics", "connector");
    /** CEE's Hanging Glass Insulator (a hanging wire spool: hangs a string of insulators from a node). */
    static final ResourceLocation CEE_HANGING_INSULATOR = ResourceLocation.fromNamespaceAndPath("electroenergetics", "hanging_glass_insulator");

    public CeeUtilityPoleBlock(Properties properties) {
        super(properties);
    }

    static boolean isCeeConnector(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(CEE_CONNECTOR);
    }

    @Override
    protected boolean isConnector(ItemStack stack) {
        return isCeeConnector(stack);
    }

    @Override
    protected boolean isHanger(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(CEE_HANGING_INSULATOR);
    }

    @Override
    protected ItemStack connectorItem() {
        return new ItemStack(BuiltInRegistries.ITEM.get(CEE_CONNECTOR));
    }

    /** Takes built-in wire risers (bridged in {@link CeeUtilityPoleDevice}). */
    @Override
    protected boolean takesRisers() {
        return true;
    }

    @Override
    protected UtilityPoleArmBlock extendedArm() {
        return ElectroEnergeticsModule.UTILITY_POLE_ARM.get();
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
        UtilityPoleLayout layout = layoutAt(level, pos);
        Map<Integer, Vec3> nodes = UtilityPoleNodes.pole(state.getValue(SEGMENT), state.getValue(FACING), layout);
        if (layout.hasRisers()) {
            nodes = new LinkedHashMap<>(nodes);
            nodes.putAll(UtilityPoleRisers.nodes(level, pos, layout));
        }
        return nodes;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        if (UtilityPoleRisers.isRiserNode(id)) {
            return UtilityPoleRisers.node(level, pos, layoutAt(level, pos), id);
        }
        return UtilityPoleNodes.pole(state.getValue(SEGMENT), state.getValue(FACING), layoutAt(level, pos), id);
    }

    /** Jumpers between two pins of one pole are fine. */
    @Override
    public boolean canSelfConnect(Level level, BlockPos pos, BlockState state, int id1, int id2) {
        return true;
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        if (UtilityPoleRisers.isRiserNode(id)) {
            return Lang.component(UtilityPoleRisers.isHead(id) ? "utility_pole.node.riser_head" : "utility_pole.node.riser_foot",
                    UtilityPoleRisers.pinName(id));
        }
        return switch (state.getValue(SEGMENT)) {
            case BASE -> PoleLighting.isLightingPin(id) ? Lang.component("utility_pole.node.streetlighting", id % 2 + 1)
                    : Lang.component(id % 2 == 0 ? "utility_pole.node.left" : "utility_pole.node.right", id / 2 + 1);
            case MID -> UtilityPoleNodes.isHanger(id) ? Lang.component("utility_pole.node.hanger")
                    : Lang.component("utility_pole.node.connector_pin", (id - 10) % 10 + 1);
            case TOP -> Lang.component("utility_pole.node.pole_mount");
        };
    }

    /** The junction box's nubs and the hanging points are 1 px; the insulators 2 px. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        if (UtilityPoleRisers.isRiserNode(id)) {
            return UtilityPoleRisers.isHead(id) ? 0.125F : 0.0625F;
        }
        return state.getValue(SEGMENT) == UtilityPoleSegment.BASE || UtilityPoleNodes.isHanger(id) ? 0.0625F : 0.125F;
    }

    // --- What CEE's SimpleElectricalDeviceBlock does ----------------

    /** Breaking it in creative takes its wires with it, without dropping them. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl && player.isCreative()) {
            removeConnections(sl, pos);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Sneak-wrenching hands its wires back as spools before the pole itself comes off. */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        removeWiresByPlayer(context.getPlayer(), context.getLevel(), context.getClickedPos());
        return super.onSneakWrenched(state, context);
    }

    static void removeConnections(ServerLevel level, BlockPos pos) {
        InfrastructureSavedData sd = InfrastructureSavedData.load(level);
        for (InWorldNodeData nodeData : sd.getNodesAt(pos)) {
            for (InWorldNodeConnection connection : sd.getConnections(nodeData)) {
                sd.removeConnection(connection);
            }
        }
    }

    // --- Create IBE -------------------------------------------------

    @Override
    public Class<UtilityPoleBlockEntity> getBlockEntityClass() {
        return UtilityPoleBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends UtilityPoleBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.UTILITY_POLE_BE.get();
    }
}
