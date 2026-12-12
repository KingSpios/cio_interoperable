package com.cio.createinteroperable.microphone.ccee;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.modules.ComputerModule;
import com.cio.createinteroperable.telephone.cee.CeeTelephoneBlock;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * The Microphone ({@code microphone}, the artist's {@code microphone.json}): a desk
 * microphone on a small base. Model coordinates are the south-facing model's (the grille
 * faces south, the three pins stick out of the base's north side), turned with
 * {@link CeeTelephoneBlock#rotateY} by {@link #angleFor}. Placed facing the player, so its
 * pins point away.
 *
 * <p>Nodes ({@link MicrophoneDevice}), all on the north side of the base: data (middle, a
 * Peripheral Cable to a computer), supply negative (west) and positive (east), 12-240 V.
 * The indicator light on the front of the base is its on/off switch, a Create value box
 * ({@link MicrophoneBlockEntity}); {@link #LIT} lights it while the microphone is on.</p>
 */
public class MicrophoneBlock extends SimpleElectricalDeviceBlock<MicrophoneDevice> implements IBE<MicrophoneBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The indicator light: switched on and powered. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static AABB box16(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16);
    }

    private static final AABB DATA_PIN = box16(7, 0, 5, 9, 2, 6);
    private static final AABB NEGATIVE_PIN = box16(6, 0, 5, 7, 1, 6);
    private static final AABB POSITIVE_PIN = box16(9, 0, 5, 10, 1, 6);
    /** The indicator light on the front of the base: where the switch's value box sits. */
    static final AABB INDICATOR = box16(7.5, 0.5, 9.5, 8.5, 1.5, 10.5);

    private static final AABB[] MODEL_BOXES = {
            box16(6, 0, 6, 10, 2, 10),        // base
            box16(7, 1, 7, 9, 6, 9),          // neck
            box16(6.8, 3, 6.8, 9.2, 8, 9.2),  // top (the grille)
            DATA_PIN, NEGATIVE_PIN, POSITIVE_PIN, INDICATOR,
    };

    private static final Vec3 DATA = new Vec3(8.0 / 16, 1.0 / 16, 5.5 / 16);
    private static final Vec3 NEGATIVE = new Vec3(6.5 / 16, 0.5 / 16, 5.5 / 16);
    private static final Vec3 POSITIVE = new Vec3(9.5 / 16, 0.5 / 16, 5.5 / 16);

    public MicrophoneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, LIT);
    }

    /** The model is drawn facing south: the blockstate's y rotation for each facing. */
    public static int angleFor(BlockState state) {
        return switch (state.getValue(FACING)) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

    private static AABB rotateAABB(AABB box, int angle) {
        Vec3 p1 = CeeTelephoneBlock.rotateY(new Vec3(box.minX, 0, box.minZ), angle);
        Vec3 p2 = CeeTelephoneBlock.rotateY(new Vec3(box.maxX, 0, box.maxZ), angle);
        return new AABB(Math.min(p1.x, p2.x), box.minY, Math.min(p1.z, p2.z),
                Math.max(p1.x, p2.x), box.maxY, Math.max(p1.z, p2.z));
    }

    private static VoxelShape buildShape(int angle) {
        VoxelShape shape = Shapes.empty();
        for (AABB box : MODEL_BOXES) {
            shape = Shapes.or(shape, Shapes.create(rotateAABB(box, angle)));
        }
        return shape;
    }

    private static final VoxelShape[] ROTATED_SHAPES = {buildShape(0), buildShape(90), buildShape(180), buildShape(270)};

    /** {@code point} (0-1 block space, the south-facing model's) turned to {@code state}'s facing. */
    public static Vec3 orient(BlockState state, Vec3 point) {
        return CeeTelephoneBlock.rotateY(point, angleFor(state));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return ROTATED_SHAPES[angleFor(state) / 90];
    }

    /** Fixed once placed; sneak-wrench pickup stays with SimpleElectricalDeviceBlock. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    // --- CEE device wiring -----------------------------------------

    @Override
    public SimulatedDeviceType<MicrophoneDevice> getDevice() {
        return ComputerModule.MICROPHONE_DEVICE.get();
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case MicrophoneDevice.POSITIVE -> Lang.component("microphone.node.positive", com.cio.createinteroperable.grid.GridStandard.current().wideRangeText());
            case MicrophoneDevice.NEGATIVE -> Lang.component("microphone.node.negative", com.cio.createinteroperable.grid.GridStandard.current().wideRangeText());
            default -> Lang.component("microphone.node.data");
        };
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        int angle = angleFor(state);
        return Map.of(
                MicrophoneDevice.POSITIVE, CeeTelephoneBlock.rotateY(POSITIVE, angle),
                MicrophoneDevice.NEGATIVE, CeeTelephoneBlock.rotateY(NEGATIVE, angle),
                MicrophoneDevice.DATA, CeeTelephoneBlock.rotateY(DATA, angle));
    }

    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        Vec3 base = switch (id) {
            case MicrophoneDevice.POSITIVE -> POSITIVE;
            case MicrophoneDevice.NEGATIVE -> NEGATIVE;
            case MicrophoneDevice.DATA -> DATA;
            default -> null;
        };
        return base == null ? null : CeeTelephoneBlock.rotateY(base, angleFor(state));
    }

    /** The supply pins are 1 px nubs, the data pin 2 px: each node's pick box is its pin. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return id == MicrophoneDevice.DATA ? 2.0F / 16 : 1.0F / 16;
    }

    // --- Create IBE ---------------------------------------------

    @Override
    public Class<MicrophoneBlockEntity> getBlockEntityClass() {
        return MicrophoneBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends MicrophoneBlockEntity> getBlockEntityType() {
        return ComputerModule.MICROPHONE_BE.get();
    }
}
