package com.cio.createinteroperable.radio.bling.ccee;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.ShapeRotation.Box;
import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.grid.GridStandard;
import com.cio.createinteroperable.modules.ComputerModule;
import com.george_vi.electroenergetics.devices.device.SimulatedDeviceType;
import com.george_vi.electroenergetics.foundation.base.SimpleElectricalDeviceBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Bling Radio ({@code radio_bling}, the artist's {@code radio_bling} OBJ): a table radio that is
 * a radio receiver like Beachparty's ({@code #createinteroperable:radio_receivers}), with its own
 * knobs instead of a screen. Model coordinates are the south-facing model's (knobs at the front,
 * +Z), turned with {@link #FACING} like the blockstate.
 *
 * <p>Pins on the back ({@link RadioBlingDevice}): 0 antenna (top, for RX antennas), 1 / 2 supply
 * +/-. Linked to a Power Kit network ({@link #KIT}) it runs from the kit instead and the supply pins
 * are gone: the model drops them and Electro Energetics drops their nodes (any wire on them comes
 * off as an item). Knobs, west to east: frequency, on/off, volume; hold right-click on the
 * frequency or volume knob and scroll to turn it, click the middle one to switch the radio on or
 * off ({@link RadioBlingKnobClient}). Clicks on a pin, or with a wire tool, are the wire's.</p>
 */
public class RadioBlingBlock extends SimpleElectricalDeviceBlock<RadioBlingDevice> implements IBE<RadioBlingBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** On a Power Kit network: no supply pins. */
    public static final BooleanProperty KIT = BooleanProperty.create("kit");
    /** On and powered: the gauge plate and needle glow. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    /** What a click lands on. */
    public enum Zone { NONE, FREQUENCY, POWER, VOLUME }

    // Model px, south-facing. The knobs stand 0.5 px proud of the front (z 10.5..11.5).
    private static final Box KNOB_FREQUENCY = new Box(4, 1.5, 10.5, 6, 3.5, 11.5);
    private static final Box KNOB_POWER = new Box(7, 1.5, 10.5, 9, 3.5, 11.5);
    private static final Box KNOB_VOLUME = new Box(10, 1.5, 10.5, 12, 3.5, 11.5);
    private static final Box PIN_ANTENNA = new Box(7.5, 5, 4, 8.5, 6, 5);
    private static final Box PIN_POSITIVE = new Box(6, 2, 3.5, 7, 3, 4.5);
    private static final Box PIN_NEGATIVE = new Box(9, 2, 3.5, 10, 3, 4.5);

    private static final Box[] BODY = {
            new Box(2, 0, 4, 14, 1, 12),    // base
            new Box(2, 1, 5, 14, 8, 11),    // cabinet, rounded top below
            new Box(2.5, 8, 5, 13.5, 9, 11),
            new Box(3, 9, 5, 13, 10, 11),
            new Box(4, 10, 5, 12, 11, 11),
            new Box(3, 1, 4, 13, 5, 5),     // back plate
            PIN_ANTENNA, KNOB_FREQUENCY, KNOB_POWER, KNOB_VOLUME,
    };

    private static final Map<Direction, VoxelShape> SHAPES = ShapeRotation.forHorizontalFacing(Direction.SOUTH, BODY);
    private static final Map<Direction, VoxelShape> SHAPES_WITH_PINS =
            ShapeRotation.forHorizontalFacing(Direction.SOUTH, withPins());

    private static final Vec3 ANTENNA = px(8, 5.5, 4.5);
    private static final Vec3 POSITIVE = px(6.5, 2.5, 4.0);
    private static final Vec3 NEGATIVE = px(9.5, 2.5, 4.0);

    private static Box[] withPins() {
        Box[] boxes = java.util.Arrays.copyOf(BODY, BODY.length + 2);
        boxes[BODY.length] = PIN_POSITIVE;
        boxes[BODY.length + 1] = PIN_NEGATIVE;
        return boxes;
    }

    private static Vec3 px(double x, double y, double z) {
        return new Vec3(x / 16, y / 16, z / 16);
    }

    public RadioBlingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(KIT, false).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, KIT, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(KIT) ? SHAPES : SHAPES_WITH_PINS).get(state.getValue(FACING));
    }

    // --- model space -> world -------------------------------------------------------

    /** Clockwise quarter turns from the south-facing model to {@code facing} (south 0, west 1, north 2, east 3). */
    public static int quarterTurns(Direction facing) {
        return facing.get2DDataValue();
    }

    /** A point of the south-facing model, turned to the block's facing (block-local, 0..1). */
    static Vec3 turn(Vec3 p, Direction facing) {
        double x = p.x, z = p.z;
        for (int i = 0; i < quarterTurns(facing); i++) {
            double nx = 1 - z;
            z = x;
            x = nx;
        }
        return new Vec3(x, p.y, z);
    }

    private static AABB turn(Box box, Direction facing) {
        Vec3 a = turn(px(box.x1(), box.y1(), box.z1()), facing);
        Vec3 b = turn(px(box.x2(), box.y2(), box.z2()), facing);
        return new AABB(a, b);
    }

    /**
     * The knob a click lands on, or {@link Zone#NONE}: a wire tool in hand or a hit on a pin is
     * always the wire's. Shared by the block and {@link RadioBlingKnobClient}.
     */
    public static Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof RadioBlingBlock) || CeeWireTools.isWireTool(held)) {
            return Zone.NONE;
        }
        Direction facing = state.getValue(FACING);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        for (Box pin : new Box[]{PIN_ANTENNA, PIN_POSITIVE, PIN_NEGATIVE}) {
            if (turn(pin, facing).inflate(1.0e-4).contains(local)) {
                return Zone.NONE;
            }
        }
        if (turn(KNOB_FREQUENCY, facing).inflate(1.0e-4).contains(local)) {
            return Zone.FREQUENCY;
        }
        if (turn(KNOB_POWER, facing).inflate(1.0e-4).contains(local)) {
            return Zone.POWER;
        }
        return turn(KNOB_VOLUME, facing).inflate(1.0e-4).contains(local) ? Zone.VOLUME : Zone.NONE;
    }

    /** The knobs are worked by {@link RadioBlingKnobClient}; the click itself only claims them. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return zoneAt(state, pos, hit, player.getMainHandItem()) == Zone.NONE ? InteractionResult.PASS : InteractionResult.CONSUME;
    }

    /** Sits where it was put; sneak-wrench pickup stays with SimpleElectricalDeviceBlock. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    // --- CEE device wiring ------------------------------------------------------------

    @Override
    public SimulatedDeviceType<RadioBlingDevice> getDevice() {
        return ComputerModule.RADIO_BLING_DEVICE.get();
    }

    @Override
    public Map<Integer, Vec3> getNodePositions(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        Map<Integer, Vec3> nodes = new LinkedHashMap<>();
        nodes.put(RadioBlingDevice.ANTENNA, turn(ANTENNA, facing));
        if (!state.getValue(KIT)) {
            nodes.put(RadioBlingDevice.POSITIVE, turn(POSITIVE, facing));
            nodes.put(RadioBlingDevice.NEGATIVE, turn(NEGATIVE, facing));
        }
        return nodes;
    }

    @Nullable
    @Override
    public Vec3 getNodePosition(Level level, BlockPos pos, BlockState state, int id) {
        return getNodePositions(level, pos, state).get(id);
    }

    @Override
    public MutableComponent getNodeLabel(Level level, BlockPos pos, BlockState state, int id) {
        return switch (id) {
            case RadioBlingDevice.POSITIVE -> Lang.component("radio_bling.node.positive", GridStandard.mainsRangeText());
            case RadioBlingDevice.NEGATIVE -> Lang.component("radio_bling.node.negative", GridStandard.mainsRangeText());
            default -> Lang.component("radio_receiver.antenna_pin");
        };
    }

    /** Every pin is a 1 px nub. */
    @Override
    public float getNodeSize(Level level, BlockPos pos, BlockState state, int id) {
        return 1.0F / 16;
    }

    // --- Create IBE -------------------------------------------------------------------

    @Override
    public Class<RadioBlingBlockEntity> getBlockEntityClass() {
        return RadioBlingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RadioBlingBlockEntity> getBlockEntityType() {
        return ComputerModule.RADIO_BLING_BE.get();
    }
}
