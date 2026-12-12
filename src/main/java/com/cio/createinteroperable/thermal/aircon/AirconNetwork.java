package com.cio.createinteroperable.thermal.aircon;

import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which Aircon Venters an HVAC line actually feeds: the venters at the ends of the Create pipes on its supply port,
 * nearest (fewest pipes away) first, each with the face the supply reaches it through, plus the venters chained to
 * them downstream (a venter chain is a duct, see {@link AirconVenterAssembly}). The same walk notices when the supply
 * pipes also reach the line's own return port: then supply and return are one network and the air would mix.
 */
public final class AirconNetwork {
    /** Pipes walked from the port at most. */
    static final int MAX_PIPES = 512;

    private AirconNetwork() {
    }

    /** A venter fed by the line and the world face its supply comes in through. */
    public record Feed(AirconVenterBlockEntity venter, Direction supplyFace) {
    }

    /**
     * What the walk found. {@code joined}: the supply pipes reach a return port (this unit's or another's), so supply
     * and return air would mix. {@code coLeads}: the lead motors of other units whose supply ports are on the same
     * pipes; they feed the same venters and share the work. {@code heaters}: the Duct Heaters touching any of the
     * supply pipes or a fed venter, nearest first.
     */
    public record Walk(List<Feed> feeds, boolean joined, Set<BlockPos> coLeads, List<BlockPos> heaters) {
        public List<AirconVenterBlockEntity> venters() {
            return feeds.stream().map(Feed::venter).toList();
        }
    }

    public static final Walk NONE = new Walk(List.of(), false, Set.of(), List.of());

    /**
     * Walks the pipes on {@code port}'s face {@code side}. {@code returnPort}/{@code returnSide} (may be null) is the
     * line's other port: reaching it means the two lines are joined.
     */
    public static Walk walk(Level level, BlockPos port, Direction side, @Nullable BlockPos returnPort, @Nullable Direction returnSide) {
        Map<BlockPos, Feed> found = new LinkedHashMap<>();
        Set<BlockPos> heaters = new java.util.LinkedHashSet<>();
        BlockPos first = port.relative(side);
        if (!level.isLoaded(first)) {
            return NONE;
        }
        BlockPos returnPipe = returnPort != null && returnSide != null ? returnPort.relative(returnSide) : null;
        boolean joined = false;
        Set<BlockPos> coLeads = new HashSet<>();
        if (level.getBlockEntity(first) instanceof AirconVenterBlockEntity direct) {
            found.put(first, new Feed(direct, side.getOpposite()));
        }
        Deque<BlockPos> frontier = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        if (FluidPropagator.getPipe(level, first) != null) {
            frontier.add(first);
        }
        while (!frontier.isEmpty() && visited.size() < MAX_PIPES) {
            BlockPos pos = frontier.poll();
            if (!visited.add(pos)) {
                continue;
            }
            if (pos.equals(returnPipe)) {
                joined = true;
            }
            BlockState state = level.getBlockState(pos);
            FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pos);
            if (pipe == null) {
                continue;
            }
            addHeaters(level, pos, heaters);
            for (Direction face : FluidPropagator.getPipeConnections(state, pipe)) {
                BlockPos next = pos.relative(face);
                if (!level.isLoaded(next)) {
                    continue;
                }
                if (next.equals(port) && face.getOpposite() == side) {
                    continue;
                }
                if (returnPort != null && next.equals(returnPort) && face.getOpposite() == returnSide) {
                    joined = true;
                    continue;
                }
                if (level.getBlockEntity(next) instanceof AirconVenterBlockEntity venter) {
                    found.putIfAbsent(next, new Feed(venter, face.getOpposite()));
                    continue;
                }
                AirconPortLink other = portLinkAt(level, next);
                if (other != null) {
                    int sign = other.portSign(face.getOpposite());
                    if (sign > 0 && other.leadPos() != null) {
                        coLeads.add(other.leadPos());
                    } else if (sign < 0) {
                        joined = true; // another unit's return port on these supply pipes
                    }
                    continue;
                }
                if (FluidPropagator.getPipe(level, next) != null && !visited.contains(next)) {
                    frontier.add(next);
                }
            }
        }
        List<Feed> withChains = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Feed feed : found.values()) {
            addChain(level, feed, withChains, seen);
        }
        for (Feed feed : withChains) {
            addHeaters(level, feed.venter().getBlockPos(), heaters);
        }
        return new Walk(List.copyOf(withChains), joined, Set.copyOf(coLeads), List.copyOf(heaters));
    }

    /** Every Duct Heater on a face of {@code pos} (loaded only). */
    private static void addHeaters(Level level, BlockPos pos, Set<BlockPos> out) {
        for (Direction d : Direction.values()) {
            BlockPos next = pos.relative(d);
            if (!out.contains(next) && level.isLoaded(next) && level.getBlockEntity(next) instanceof DuctHeaterInfo) {
                out.add(next.immutable());
            }
        }
    }

    /** The line link of a motor or Heating Inverter at {@code pos}, or null. */
    @Nullable
    private static AirconPortLink portLinkAt(Level level, BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if (be instanceof AirconMotorBottomInfo info) {
            return info.unit().link();
        }
        return be instanceof AirconIntakeBlockEntity inverter ? inverter.link() : null;
    }

    /**
     * {@code feed} and the venters chained to it downstream (away from its supply face along its duct axis, same
     * orientation), each fed through the face towards the one before it.
     */
    private static void addChain(Level level, Feed feed, List<Feed> out, Set<BlockPos> seen) {
        AirconVenterBlockEntity venter = feed.venter();
        if (!seen.add(venter.getBlockPos())) {
            return;
        }
        out.add(feed);
        BlockState state = venter.getBlockState();
        if (!(state.getBlock() instanceof AirconVenterBlock)) {
            return;
        }
        Direction facing = state.getValue(AirconVenterBlock.FACING);
        Direction along = feed.supplyFace().getOpposite();
        if (along != AirconVenterBlock.rotate(Direction.WEST, facing) && along != AirconVenterBlock.rotate(Direction.EAST, facing)) {
            return; // fed through a face that is not a duct end: no chain to follow
        }
        BlockPos pos = venter.getBlockPos();
        for (int i = 1; i < AirconVenterAssembly.MAX_CHAIN; i++) {
            pos = pos.relative(along);
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof AirconVenterBlockEntity next)
                    || !AirconVenterAssembly.sameOrientation(next.getBlockState(), state)) {
                break;
            }
            if (seen.add(pos)) {
                out.add(new Feed(next, feed.supplyFace()));
            }
        }
    }
}
