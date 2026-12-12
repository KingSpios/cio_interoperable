package com.cio.createinteroperable.cee;

import com.cio.createinteroperable.CIOTooltips;
import com.cio.createinteroperable.CIODevices;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.modules.ElectroEnergeticsModule;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import com.cio.createinteroperable.pole.UtilityPoleSegment;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The CEE-only delta - star three-phase transformers (see {@link CeeTriPhaseTransformerDevice}),
 * one block each, in two {@link Size}s: the "Compact 3-Phase Transformer" (id
 * {@code cee_tri_phase_transformer}, 15 kW, the artist's {@code tri_phase_cio_transformer}) and
 * the "3-Phase Transformer" (id {@code cee_tri_phase_transformer_large}, 30 kW, the artist's
 * {@code tri_phase_cio_transformer_chonky}, a deeper tank with upright bushings).
 *
 * <p>In the model's frame (FACING = NORTH): L1 / L2 / L3 IN are the three bars on top, west to
 * east (nodes 0-2); L1 / L2 / L3 OUT the tips of the three bushings on the north face
 * (nodes 3-5) and the neutral OUT the low horizontal pin there (node 6). The four {@code pole_pin}
 * stubs on that face go against the pole: {@code FACING} is that side, and placed against a
 * pole's side it turns that way by itself. On the pole it stands on the same transformer shelf
 * as CEE's Transformer (tag {@code utility_pole_transformers}).</p>
 *
 * <p>The third, {@link Size#CEE_STYLE} ("CEE 3-Phase Transformer", id
 * {@code cee_style_tri_phase_transformer}), is the Compact one in Electro Energetics' synchroscope
 * case: it hangs on the pole by its back on the tall bracket, as the CEE Inverter does (tag
 * {@code utility_pole_mountable}), and its {@code FACING} is its front.</p>
 */
public class CeeTriPhaseTransformerBlock extends SimpleElectricalDeviceBlock<CeeTriPhaseTransformerDevice>
        implements ProperWaterloggedBlock, IBE<CeeTriPhaseTransformerBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** The two sizes: rating, node centres and outline, each from its own model. */
    public enum Size {
        /**
         * 15 kW. Node centres (1/16 voxels, FACING = NORTH): the bushing tips are the artist's
         * {@code L*_out} tops turned -22.5 degrees about x round (8, 8.68, 4.46), as the model does.
         */
        COMPACT(15000.0, new Vec3[]{
                px(5, 12.6, 8.59), px(8, 12.6, 8.59), px(11, 12.6, 8.59),
                px(5, 11.4, 2.3), px(8, 11.4, 2.3), px(11, 11.4, 2.3),
                px(11, 2.06, 2.6),
        }, COMPACT_BODY),
        /** 30 kW, the chonky tank: upright bushings, tips at z 0.86, neutral pin end at z 0.5. */
        LARGE(30000.0, new Vec3[]{
                px(5, 12.6, 10.99), px(8, 12.6, 10.99), px(11, 12.6, 10.99),
                px(5, 11.9, 0.86), px(8, 11.9, 0.86), px(11, 11.9, 0.86),
                px(11, 2.5, 0.6),
        }, LARGE_BODY),
        /**
         * 15 kW in Electro Energetics' synchroscope case (the artist's {@code tri_phase_cee_transformer},
         * the CEE Inverter's case): L1-L3 IN on the top rail where the Synchroscope and the CEE Inverter
         * have theirs (x 5 / 8 / 11); L1-L3 OUT the tips of the three insulators on the front, tilted
         * -22.5 degrees about x round (8, 8.9, 8.66); the neutral the horizontal pin under them. The
         * bottom rail has no pins. The back (south in the model) goes against the pole or wall, so
         * {@code FACING} is the front here, unlike the other two.
         */
        CEE_STYLE(15000.0, new Vec3[]{
                px(5, 14, 14), px(8, 14, 14), px(11, 14, 14),
                px(5, 13.7, 5.3), px(8, 13.7, 5.3), px(11, 13.7, 5.3),
                px(11, 5.96, 7.6),
        }, CEE_STYLE_BODY);

        public final double maxPower;
        final Vec3[] nodes;
        final Map<Direction, VoxelShape> shapes;

        Size(double maxPower, Vec3[] nodes, ShapeRotation.Box[] body) {
            this.maxPower = maxPower;
            this.nodes = nodes;
            this.shapes = ShapeRotation.forHorizontalFacing(body);
        }

        /** "15 kW" / "30 kW" lang key suffix. */
        String key() {
            return switch (this) {
                case COMPACT -> "tri_transformer";
                case LARGE -> "tri_transformer_large";
                case CEE_STYLE -> "tri_transformer_cee";
            };
        }

        /** The back (opposite {@code FACING}) is the side against the pole: the synchroscope case. */
        public boolean backToPole() {
            return this == CEE_STYLE;
        }
    }

    private static final ShapeRotation.Box[] LARGE_BODY = {
            new ShapeRotation.Box(2, 0, 2, 14, 12, 14),           // body_box (two halves)
            new ShapeRotation.Box(3, 0, 14, 12, 12, 16),          // back fins (drawn to 17, clipped here)
            new ShapeRotation.Box(0, 0, 3.2, 2, 12, 13.3),        // west fins (drawn to -0.75, clipped here)
            new ShapeRotation.Box(14, 0, 3.2, 16, 12, 13.3),      // east fins (drawn to 16.75, clipped here)
            new ShapeRotation.Box(4, 12, 9, 6, 13, 13),           // L1 in
            new ShapeRotation.Box(7, 12, 9, 9, 13, 13),           // L2 in
            new ShapeRotation.Box(10, 12, 9, 12, 13, 13),         // L3 in
            new ShapeRotation.Box(4, 6, 0, 6, 12.1, 2),           // L1 bushing (rings drawn to -0.14)
            new ShapeRotation.Box(7, 6, 0, 9, 12.1, 2),           // L2 bushing
            new ShapeRotation.Box(10, 6, 0, 12, 12.1, 2),         // L3 bushing
            new ShapeRotation.Box(10, 1.5, 0, 12, 3.5, 2),        // neutral
    };

    private static final ShapeRotation.Box[] COMPACT_BODY = {
            new ShapeRotation.Box(2, 0, 5.6, 14, 12, 11.6),       // body_box
            new ShapeRotation.Box(3, 0, 11.6, 12, 12, 14.6),      // back fins
            new ShapeRotation.Box(0, 0, 6.8, 2, 12, 10.9),        // west fins (drawn to -0.75, clipped here)
            new ShapeRotation.Box(14, 0, 6.8, 16, 12, 10.9),      // east fins (drawn to 16.75, clipped here)
            new ShapeRotation.Box(4, 12, 6.6, 6, 13, 10.6),       // L1 in
            new ShapeRotation.Box(7, 12, 6.6, 9, 13, 10.6),       // L2 in
            new ShapeRotation.Box(10, 12, 6.6, 12, 13, 10.6),     // L3 in
            new ShapeRotation.Box(4, 6, 1.8, 6, 12, 5.6),         // L1 bushing
            new ShapeRotation.Box(7, 6, 1.8, 9, 12, 5.6),         // L2 bushing
            new ShapeRotation.Box(10, 6, 1.8, 12, 12, 5.6),       // L3 bushing
            new ShapeRotation.Box(10, 1, 2, 12, 3, 5.6),          // neutral
            new ShapeRotation.Box(6, 1, 3.6, 10, 2, 5.6),         // pole pins, low pair
            new ShapeRotation.Box(6, 4, 3.6, 10, 5, 5.6),         // pole pins, high pair
    };
    private static final ShapeRotation.Box[] CEE_STYLE_BODY = {
            new ShapeRotation.Box(2, 2, 9, 14, 14, 16),           // the synchroscope case
            new ShapeRotation.Box(3, 14, 12, 13, 16, 16),         // top rail (L1-L3 IN)
            new ShapeRotation.Box(3, 0, 12, 13, 2, 16),           // bottom rail (no pins)
            new ShapeRotation.Box(0, 2, 10.8, 2, 14, 14.9),       // west fins (drawn to -0.75, clipped here)
            new ShapeRotation.Box(14, 2, 10.8, 16, 14, 14.9),     // east fins (drawn to 16.75, clipped here)
            new ShapeRotation.Box(4, 9, 5, 6, 14, 9),             // L1 insulator, tilted
            new ShapeRotation.Box(7, 9, 5, 9, 14, 9),             // L2 insulator
            new ShapeRotation.Box(10, 9, 5, 12, 14, 9),           // L3 insulator
            new ShapeRotation.Box(10, 4.4, 7, 12, 7, 9),          // neutral
    };
    private final Size size;

    public Size size() {
        return size;
    }

    private static Vec3 px(double x, double y, double z) {
        return new Vec3(x / 16, y / 16, z / 16);
    }

    public CeeTriPhaseTransformerBlock(Size size, Properties properties) {
        super(properties);
        this.size = size;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, WATERLOGGED);
    }

    /** Seeds a freshly created device with the slider's ratio, as CEE's TransformerBlock does. */
    @Override
    public CompoundTag getDefaultDeviceData(Level level, BlockPos pos, BlockState state) {
        CompoundTag tag = new CompoundTag();
        if (level.getBlockEntity(pos) instanceof CeeTriPhaseTransformerBlockEntity be) {
            tag.putDouble("Ratio", CeeTriPhaseTransformerBlockEntity.indexToRatio(be.getRatioIndex()));
        }
        return tag;
    }

    /** A Utility Pole MID or TOP (not the BASE) stands on {@code side} of {@code pos}. */
    static boolean poleAt(BlockGetter level, BlockPos pos, Direction side) {
        BlockState state = level.getBlockState(pos.relative(side));
        return state.getBlock() instanceof UtilityPoleBlock<?>
                && state.getValue(UtilityPoleBlock.SEGMENT) != UtilityPoleSegment.BASE;
    }

    /**
     * Against a pole's side, the pole side faces the pole. Elsewhere the outputs face the player
     * (sneak to turn it round), like CEE's Transformer facing its primary at the player.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction facing;
        if (face.getAxis().isHorizontal() && poleAt(context.getLevel(), context.getClickedPos(), face.getOpposite())) {
            // The pole side to the pole: the CEE case's front faces away from it; the tanks' FACING is it.
            facing = size.backToPole() ? face : face.getOpposite();
        } else {
            facing = context.getHorizontalDirection().getOpposite();
            if (context.getPlayer() != null && context.getPlayer().isShiftKeyDown()) {
                facing = facing.getOpposite();
            }
        }
        return withWater(defaultBlockState().setValue(FACING, facing), context);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return size.shapes.get(state.getValue(FACING));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        updateWater(level, state, pos);
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return fluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CIOTooltips.summary(tooltip, Lang.component("tri_transformer.tooltip.summary"));
        tooltip.add(Lang.component("tri_transformer.tooltip.max_power").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(" ").append(Lang.component(size.key() + ".tooltip.max_power_value"))
                .withStyle(ChatFormatting.GOLD));
        TransformerOvervoltage.appendRating(tooltip);
        CIOTooltips.details(tooltip, Lang.component(size.key() + ".tooltip"));
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<CeeTriPhaseTransformerDevice> getDevice() {
        return switch (size) {
            case COMPACT -> CIODevices.TRI_PHASE_TRANSFORMER.get();
            case LARGE -> CIODevices.TRI_PHASE_TRANSFORMER_LARGE.get();
            case CEE_STYLE -> CIODevices.TRI_PHASE_TRANSFORMER_CEE_STYLE.get();
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = CeeTelephoneBlock.angleFor(state);
        Map<Integer, Vec3> nodes = new HashMap<>();
        for (int id = 0; id < size.nodes.length; id++) {
            nodes.put(id, CeeTelephoneBlock.rotateY(size.nodes[id], angle));
        }
        return nodes;
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        if (id < 0 || id >= size.nodes.length) {
            return null;
        }
        return CeeTelephoneBlock.rotateY(size.nodes[id], CeeTelephoneBlock.angleFor(state));
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        if (id == CeeTriPhaseTransformerDevice.NEUTRAL) {
            return Lang.component("tri_transformer.node.neutral");
        }
        return id < CeeTriPhaseTransformerDevice.L1_OUT
                ? Lang.component("tri_transformer.node.primary", id + 1)
                : Lang.component("tri_transformer.node.secondary", id - CeeTriPhaseTransformerDevice.L1_OUT + 1);
    }

    /** 2 px nubs: the pins are 3 px apart. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 0.125F;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<CeeTriPhaseTransformerBlockEntity> getBlockEntityClass() {
        return CeeTriPhaseTransformerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CeeTriPhaseTransformerBlockEntity> getBlockEntityType() {
        return ElectroEnergeticsModule.CEE_TRI_PHASE_TRANSFORMER_BE.get();
    }
}
