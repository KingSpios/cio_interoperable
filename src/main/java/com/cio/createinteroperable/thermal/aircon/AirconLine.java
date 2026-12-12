package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CIOProperties;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.thermal.aircon.cee.AirconCeeNodes;
import com.cio.createinteroperable.thermal.aircon.cpg.PgAirconMotorSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * An HVAC unit built from Aircon Motors and Heating Inverters (the {@link AirconIntakeBlock} block), all facing the
 * same way, in one of two shapes:
 * <ul>
 *   <li><b>A line</b>: up to {@link #MAX_MOTORS} motors in a row with up to {@link #MAX_INVERTERS} inverters after
 *   them. Along the model frame it runs west to east: {@code [motor]..[lead motor][inverter]..}. The line's two ends
 *   are its ports.</li>
 *   <li><b>A stack</b> (a "totem"): a base layer of one motor and one inverter beside it, and up to
 *   {@link #MAX_LAYERS} - 1 more such layers on top ({@link CIOProperties#AIRCON_STACKED}). Only the base layer has
 *   connection points: the base motor's pins and the base layer's two side faces as ports. Upper layers have no pins,
 *   no pipe ports and a grate where the pipe opening is drawn.</li>
 * </ul>
 * The lead motor (beside the inverters; in a stack the base motor) alone keeps its pins and powers the unit; every
 * other motor is a {@link CIOProperties#AIRCON_LINKED follower}: no pins (PG terminals shrunk out of reach, CEE nodes
 * removed, their wires dropped). Every motor adds cooling, every inverter a heating element. The tier is
 * {@code min(motors, inverters)}: Basic, Domestic, Premium, Commercial ({@link AirconMotorUnit#tier()}).
 * <p>
 * Wrench any block to assemble ({@link #tryAssemble}). The lead re-reads the unit every second from the blocks'
 * {@link CIOProperties#AIRCON_ASSEMBLED} flags, so a removed block simply shrinks it. Always loaded: motors are
 * recognised only through {@link AirconMotorBottomMarker}.
 */
public final class AirconLine {
    public static final int MAX_MOTORS = 4, MAX_INVERTERS = 4, MAX_LAYERS = 4;

    private AirconLine() {
    }

    /**
     * What a scan from the lead found. Line: motors lead first (going west), inverters nearest first (going east).
     * Stack: motors and inverters base first (going up).
     */
    public record Layout(BlockPos lead, Direction facing, List<BlockPos> motors, List<BlockPos> inverters, boolean stack) {
        public int motorCount() {
            return motors.size();
        }

        public int inverterCount() {
            return inverters.size();
        }

        /** The west end block (model frame); a stack's ports are on its base layer. */
        public BlockPos westEnd() {
            return stack ? lead : motors.get(motors.size() - 1);
        }

        public BlockPos eastEnd() {
            if (stack) {
                return inverters.get(0);
            }
            return inverters.isEmpty() ? lead : inverters.get(inverters.size() - 1);
        }

        public Direction west() {
            return AirconMotorUnit.rotate(Direction.WEST, facing);
        }

        public Direction east() {
            return AirconMotorUnit.rotate(Direction.EAST, facing);
        }

        public boolean contains(BlockPos pos) {
            return motors.contains(pos) || inverters.contains(pos);
        }
    }

    public static boolean isMotor(BlockState state) {
        return state.getBlock() instanceof AirconMotorBottomMarker && state.hasProperty(CIOProperties.AIRCON_ASSEMBLED);
    }

    public static boolean isInverter(BlockState state) {
        return state.getBlock() instanceof AirconIntakeBlock;
    }

    @Nullable
    public static Direction facingOf(BlockState state) {
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
    }

    private static boolean assembled(BlockState state) {
        return state.hasProperty(CIOProperties.AIRCON_ASSEMBLED) && state.getValue(CIOProperties.AIRCON_ASSEMBLED);
    }

    public static boolean stacked(BlockState state) {
        return state.hasProperty(CIOProperties.AIRCON_STACKED) && state.getValue(CIOProperties.AIRCON_STACKED);
    }

    private static boolean sameLine(BlockState state, Direction facing) {
        return (isMotor(state) || isInverter(state)) && facingOf(state) == facing;
    }

    private static boolean motorOf(BlockState state, Direction facing) {
        return isMotor(state) && facingOf(state) == facing;
    }

    private static boolean inverterOf(BlockState state, Direction facing) {
        return isInverter(state) && facingOf(state) == facing;
    }

    /**
     * The lead motor of the unit {@code pos} belongs to: an unassembled motor leads itself, an assembled motor's lead
     * is the east-most assembled motor of its run, an assembled inverter's lead is the motor its run starts from, and
     * an upper stack layer's is its base layer's. Null for an unassembled inverter or a broken unit. Block states only.
     */
    @Nullable
    public static BlockPos leadOf(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Direction facing = facingOf(state);
        if (facing == null) {
            return null;
        }
        if (stacked(state)) {
            BlockPos at = pos;
            for (int i = 0; i < MAX_LAYERS; i++) {
                BlockPos below = at.below();
                BlockState s = level.getBlockState(below);
                if (s.getBlock() != state.getBlock() && !(isMotor(s) && isMotor(state))) {
                    return null;
                }
                if (facingOf(s) != facing || !assembled(s)) {
                    return null;
                }
                if (!stacked(s)) {
                    return leadOf(level, below);
                }
                at = below;
            }
            return null;
        }
        Direction west = AirconMotorUnit.rotate(Direction.WEST, facing), east = west.getOpposite();
        if (isMotor(state)) {
            if (!assembled(state)) {
                return pos;
            }
            BlockPos at = pos;
            for (int i = 0; i < MAX_MOTORS + MAX_INVERTERS; i++) {
                BlockState next = level.getBlockState(at.relative(east));
                if (!isMotor(next) || facingOf(next) != facing || !assembled(next) || stacked(next)) {
                    return at;
                }
                at = at.relative(east);
            }
            return at;
        }
        if (isInverter(state) && assembled(state)) {
            BlockPos at = pos;
            for (int i = 0; i <= MAX_INVERTERS; i++) {
                BlockPos next = at.relative(west);
                BlockState nextState = level.getBlockState(next);
                if (isMotor(nextState) && facingOf(nextState) == facing && assembled(nextState)) {
                    return next;
                }
                if (!isInverter(nextState) || facingOf(nextState) != facing || !assembled(nextState)) {
                    return null;
                }
                at = next;
            }
        }
        return null;
    }

    /**
     * The unit led by the motor at {@code lead}: the assembled motors west of it and the assembled inverters east of it
     * (one past each limit, so a too-long row is noticed); and, when that is exactly one motor and one inverter, the
     * stacked layers on top. A lead that is not assembled is a unit of one.
     */
    public static Layout scan(BlockGetter level, BlockPos lead) {
        BlockState state = level.getBlockState(lead);
        Direction facing = facingOf(state);
        if (facing == null) {
            facing = Direction.NORTH;
        }
        List<BlockPos> motors = new ArrayList<>();
        List<BlockPos> inverters = new ArrayList<>();
        motors.add(lead);
        if (assembled(state)) {
            Direction west = AirconMotorUnit.rotate(Direction.WEST, facing), east = west.getOpposite();
            BlockPos at = lead.relative(west);
            while (motors.size() <= MAX_MOTORS) {
                BlockState s = level.getBlockState(at);
                if (!motorOf(s, facing) || !assembled(s) || stacked(s)) {
                    break;
                }
                motors.add(at);
                at = at.relative(west);
            }
            at = lead.relative(east);
            while (inverters.size() <= MAX_INVERTERS) {
                BlockState s = level.getBlockState(at);
                if (!inverterOf(s, facing) || !assembled(s) || stacked(s)) {
                    break;
                }
                inverters.add(at);
                at = at.relative(east);
            }
            if (motors.size() == 1 && inverters.size() == 1) {
                BlockPos motor = lead, inverter = inverters.get(0);
                boolean any = false;
                for (int layer = 1; layer < MAX_LAYERS; layer++) {
                    motor = motor.above();
                    inverter = inverter.above();
                    BlockState m = level.getBlockState(motor), i = level.getBlockState(inverter);
                    if (!motorOf(m, facing) || !inverterOf(i, facing) || !assembled(m) || !assembled(i) || !stacked(m) || !stacked(i)) {
                        break;
                    }
                    motors.add(motor);
                    inverters.add(inverter);
                    any = true;
                }
                if (any) {
                    return new Layout(lead, facing, List.copyOf(motors), List.copyOf(inverters), true);
                }
            }
        }
        return new Layout(lead, facing, List.copyOf(motors), List.copyOf(inverters), false);
    }

    /** What a wrench click on an HVAC block did. */
    public enum Result {
        /** Not part of anything that could be a unit (a lone motor rotates instead). */
        NONE,
        /** The unit was assembled or grew. */
        ASSEMBLED,
        /** The row holds more than {@link #MAX_MOTORS} motors or {@link #MAX_INVERTERS} inverters; nothing changed. */
        TOO_LONG,
        /** The stack is more than {@link #MAX_LAYERS} layers tall; nothing changed. */
        TOO_TALL,
        /** Already assembled exactly like this. */
        UNCHANGED
    }

    /** The action-bar message for a refused unit. */
    public static void tellTooBig(UseOnContext context, Result result) {
        if (context.getLevel().isClientSide || context.getPlayer() == null) {
            return;
        }
        context.getPlayer().displayClientMessage(result == Result.TOO_TALL
                ? Lang.component("aircon.line.too_tall", MAX_LAYERS)
                : Lang.component("aircon.line.too_long", MAX_MOTORS, MAX_INVERTERS), true);
    }

    /** Assembles the stack or the row through {@code pos} (a stack when there is a motor + inverter layer above or below). */
    public static Result tryAssemble(Level level, BlockPos pos) {
        BlockState clicked = level.getBlockState(pos);
        Direction facing = facingOf(clicked);
        if (facing == null || !(isMotor(clicked) || isInverter(clicked))) {
            return Result.NONE;
        }
        Result stack = tryAssembleStack(level, pos, clicked, facing);
        return stack != Result.NONE ? stack : tryAssembleRow(level, pos, facing);
    }

    /**
     * A stack: the clicked block and its layer partner (the inverter east of a motor, the motor west of an inverter),
     * and the motor + inverter layers directly above and below them. Needs at least two layers, and a base layer that
     * is exactly one motor and one inverter (no row continues it sideways).
     */
    private static Result tryAssembleStack(Level level, BlockPos pos, BlockState clicked, Direction facing) {
        Direction west = AirconMotorUnit.rotate(Direction.WEST, facing), east = west.getOpposite();
        BlockPos motor = isMotor(clicked) ? pos : pos.relative(west);
        BlockPos inverter = motor.relative(east);
        if (!motorOf(level.getBlockState(motor), facing) || !inverterOf(level.getBlockState(inverter), facing)) {
            return Result.NONE;
        }
        for (int i = 0; i < 16 && motorOf(level.getBlockState(motor.below()), facing)
                && inverterOf(level.getBlockState(inverter.below()), facing); i++) {
            motor = motor.below();
            inverter = inverter.below();
        }
        List<BlockPos> motors = new ArrayList<>(), inverters = new ArrayList<>();
        BlockPos m = motor, inv = inverter;
        for (int i = 0; i < 16 && motorOf(level.getBlockState(m), facing) && inverterOf(level.getBlockState(inv), facing); i++) {
            motors.add(m);
            inverters.add(inv);
            m = m.above();
            inv = inv.above();
        }
        if (motors.size() < 2) {
            return Result.NONE;
        }
        // The base layer must stand alone sideways, or this is a row with something on top of it.
        if (motorOf(level.getBlockState(motor.relative(west)), facing) || inverterOf(level.getBlockState(inverter.relative(east)), facing)) {
            return Result.NONE;
        }
        if (motors.size() > MAX_LAYERS) {
            return Result.TOO_TALL;
        }
        BlockState leadState = level.getBlockState(motor);
        boolean supplyEast = leadState.hasProperty(CIOProperties.AIRCON_SUPPLY_EAST) && leadState.getValue(CIOProperties.AIRCON_SUPPLY_EAST);
        boolean changed = false;
        for (int layer = 0; layer < motors.size(); layer++) {
            boolean upper = layer > 0;
            changed |= set(level, motors.get(layer), true, upper, upper, supplyEast);
            changed |= set(level, inverters.get(layer), true, false, upper, supplyEast);
        }
        return changed ? Result.ASSEMBLED : Result.UNCHANGED;
    }

    /**
     * A row: every same-facing motor touching {@code pos} in a straight run (model west-east), then the inverters east
     * of the east-most motor. Followers get {@link CIOProperties#AIRCON_LINKED}; the lead keeps its pins. Inverters
     * alone (no motor) are refused.
     */
    private static Result tryAssembleRow(Level level, BlockPos pos, Direction facing) {
        Direction west = AirconMotorUnit.rotate(Direction.WEST, facing), east = west.getOpposite();
        BlockPos start = pos;
        for (int i = 0; i < 16 && sameLine(level.getBlockState(start.relative(west)), facing); i++) {
            start = start.relative(west);
        }
        List<BlockPos> run = new ArrayList<>();
        BlockPos at = start;
        for (int i = 0; i < 16 && sameLine(level.getBlockState(at), facing); i++) {
            run.add(at);
            at = at.relative(east);
        }
        List<BlockPos> motors = new ArrayList<>();
        List<BlockPos> inverters = new ArrayList<>();
        for (BlockPos p : run) {
            boolean motor = isMotor(level.getBlockState(p));
            if (motor && inverters.isEmpty()) {
                motors.add(p);
            } else if (!motor && !motors.isEmpty()) {
                inverters.add(p);
            } else if (motor) {
                break;
            }
        }
        if (motors.isEmpty() || (motors.size() == 1 && inverters.isEmpty())) {
            return Result.NONE;
        }
        if (!motors.contains(pos) && !inverters.contains(pos)) {
            return Result.NONE;
        }
        if (motors.size() > MAX_MOTORS || inverters.size() > MAX_INVERTERS) {
            return Result.TOO_LONG;
        }
        BlockPos lead = motors.get(motors.size() - 1);
        BlockState leadState = level.getBlockState(lead);
        boolean supplyEast = leadState.hasProperty(CIOProperties.AIRCON_SUPPLY_EAST) && leadState.getValue(CIOProperties.AIRCON_SUPPLY_EAST);
        boolean changed = false;
        for (BlockPos p : motors) {
            changed |= set(level, p, true, !p.equals(lead), false, supplyEast);
        }
        for (BlockPos p : inverters) {
            changed |= set(level, p, true, false, false, supplyEast);
        }
        return changed ? Result.ASSEMBLED : Result.UNCHANGED;
    }

    /** Writes one block's unit flags; a motor that becomes a follower loses its wires. Returns whether it changed. */
    private static boolean set(Level level, BlockPos p, boolean assembled, boolean linked, boolean stacked, boolean supplyEast) {
        BlockState s = level.getBlockState(p);
        BlockState next = s.setValue(CIOProperties.AIRCON_ASSEMBLED, assembled);
        if (next.hasProperty(CIOProperties.AIRCON_LINKED)) {
            next = next.setValue(CIOProperties.AIRCON_LINKED, linked);
        }
        if (next.hasProperty(CIOProperties.AIRCON_STACKED)) {
            next = next.setValue(CIOProperties.AIRCON_STACKED, stacked);
        }
        if (next.hasProperty(CIOProperties.AIRCON_SUPPLY_EAST)) {
            next = next.setValue(CIOProperties.AIRCON_SUPPLY_EAST, supplyEast);
        }
        if (next == s) {
            return false;
        }
        if (!level.isClientSide) {
            level.setBlockAndUpdate(p, next);
            afterPinsChanged(level, p, s, next);
        }
        return true;
    }

    /**
     * After a motor's state changed: PG wires come off a motor that just became a follower, and PG's and CEE's view of
     * its pins is refreshed (a follower has none).
     */
    public static void afterPinsChanged(Level level, BlockPos pos, BlockState before, BlockState after) {
        if (level.isClientSide || !isMotor(after)) {
            return;
        }
        boolean wasLinked = before.hasProperty(CIOProperties.AIRCON_LINKED) && before.getValue(CIOProperties.AIRCON_LINKED);
        boolean linked = after.getValue(CIOProperties.AIRCON_LINKED);
        if (Mods.POWER_GRID.present()) {
            if (linked && !wasLinked) {
                PgAirconMotorSupport.dropWiresIfPgBottom(level, pos, after.getBlock());
            }
            PgAirconMotorSupport.refreshIfPgBottom(level, pos, after.getBlock());
        }
        if (Mods.ELECTRO_ENERGETICS.present() && linked != wasLinked && level instanceof ServerLevel serverLevel) {
            AirconCeeNodes.refresh(serverLevel, pos);
        }
    }

    /**
     * A unit block's neighbour changed. An upper stack layer whose block below is no longer its assembled twin comes off
     * (and the layers above follow, each seeing its own block below change). A row follower whose east neighbour is no
     * longer an assembled motor leads itself again (pins back); an inverter whose west neighbour is no longer part of
     * the unit comes off. Called from the motor blocks' and the inverter's {@code updateShape}.
     */
    public static BlockState onNeighbourChanged(BlockState state, Direction direction, BlockState neighbour) {
        Direction facing = facingOf(state);
        if (facing == null || !assembled(state)) {
            return state;
        }
        Direction west = AirconMotorUnit.rotate(Direction.WEST, facing), east = west.getOpposite();
        if (stacked(state)) {
            if (direction == Direction.DOWN) {
                boolean twin = (isMotor(state) ? motorOf(neighbour, facing) : inverterOf(neighbour, facing)) && assembled(neighbour);
                if (!twin) {
                    return loose(state);
                }
            } else if (isInverter(state) && direction == west && !(motorOf(neighbour, facing) && assembled(neighbour))) {
                return loose(state);
            } else if (isMotor(state) && direction == east && !(inverterOf(neighbour, facing) && assembled(neighbour))) {
                return loose(state);
            }
            return state;
        }
        if (isMotor(state) && direction == east && state.hasProperty(CIOProperties.AIRCON_LINKED)
                && state.getValue(CIOProperties.AIRCON_LINKED)
                && !(isMotor(neighbour) && facingOf(neighbour) == facing && assembled(neighbour) && !stacked(neighbour))) {
            return loose(state);
        }
        if (isInverter(state) && direction == west
                && !(sameLine(neighbour, facing) && assembled(neighbour) && !stacked(neighbour))) {
            return loose(state);
        }
        return state;
    }

    /** A block that left its unit: plain again, white finish. */
    public static BlockState loose(BlockState state) {
        BlockState next = state.setValue(CIOProperties.AIRCON_ASSEMBLED, false);
        if (next.hasProperty(CIOProperties.AIRCON_LINKED)) {
            next = next.setValue(CIOProperties.AIRCON_LINKED, false);
        }
        if (next.hasProperty(CIOProperties.AIRCON_STACKED)) {
            next = next.setValue(CIOProperties.AIRCON_STACKED, false);
        }
        if (next.hasProperty(CIOProperties.AIRCON_FINISH)) {
            next = next.setValue(CIOProperties.AIRCON_FINISH, 0);
        }
        return next;
    }

    /** The world face of {@code pos} the unit's supply air leaves through, given the panel's choice, or null if {@code pos} is not that end. */
    @Nullable
    public static Direction supplySideAt(Layout layout, BlockPos pos, boolean supplyEast) {
        BlockPos end = supplyEast ? layout.eastEnd() : layout.westEnd();
        return end.equals(pos) ? (supplyEast ? layout.east() : layout.west()) : null;
    }

    /** The world face of {@code pos} the return air comes in through, or null if {@code pos} is not that end. */
    @Nullable
    public static Direction returnSideAt(Layout layout, BlockPos pos, boolean supplyEast) {
        BlockPos end = supplyEast ? layout.westEnd() : layout.eastEnd();
        return end.equals(pos) ? (supplyEast ? layout.west() : layout.east()) : null;
    }
}
