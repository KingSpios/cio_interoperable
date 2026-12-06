package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.compat.PipesNPhysicsPipeContent;
import com.cio.createinteroperable.mixin.PipeConnectionFlowAccessor;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.PipeConnection;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * The end of an HVAC unit's purge: after it has blown out for a couple of seconds, every pipe on the networks of its
 * supply and return ports is emptied (Create's flows, and Pipes n Physics' stored content), and every venter on them
 * drops the air it holds and is told which air comes next. The pipes are then clean for the other kind of air: nothing
 * of the old kind is left to meet the new one, so the unit never waits on a pipe standing full of the wrong gas.
 */
public final class AirconPurge {
    /** Pipes emptied per network at most. */
    private static final int MAX_PIPES = 256;

    private AirconPurge() {
    }

    /**
     * Empties the pipes reached from {@code port}'s face {@code side} and resets the venters on them for
     * {@code hot} air. Returns how many pipes were emptied.
     */
    public static int flush(ServerLevel level, @Nullable BlockPos port, @Nullable Direction side, boolean hot) {
        if (port == null || side == null) {
            return 0;
        }
        BlockPos first = port.relative(side);
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> venters = new HashSet<>();
        Deque<BlockPos> frontier = new ArrayDeque<>();
        if (level.isLoaded(first) && level.getBlockEntity(first) instanceof AirconVenterBlockEntity direct) {
            flushVenter(level, direct, hot, venters);
        }
        if (level.isLoaded(first) && FluidPropagator.getPipe(level, first) != null) {
            frontier.add(first);
        }
        int emptied = 0;
        while (!frontier.isEmpty() && visited.size() < MAX_PIPES) {
            BlockPos pos = frontier.poll();
            if (!visited.add(pos)) {
                continue;
            }
            FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pos);
            if (pipe == null) {
                continue;
            }
            empty(level, pos, pipe);
            emptied++;
            BlockState state = level.getBlockState(pos);
            for (Direction face : FluidPropagator.getPipeConnections(state, pipe)) {
                BlockPos next = pos.relative(face);
                if (!level.isLoaded(next) || visited.contains(next)) {
                    continue;
                }
                if (level.getBlockEntity(next) instanceof AirconVenterBlockEntity venter) {
                    flushVenter(level, venter, hot, venters);
                    continue;
                }
                if (FluidPropagator.getPipe(level, next) != null) {
                    frontier.add(next);
                }
            }
        }
        return emptied;
    }

    /** Drops every flow in one pipe (both mods), with a puff of the air let out. */
    private static void empty(ServerLevel level, BlockPos pos, FluidTransportBehaviour pipe) {
        boolean had = false;
        for (Direction d : Direction.values()) {
            PipeConnection connection = pipe.getConnection(d);
            if (connection != null && pipe.getFlow(d) != null) {
                ((PipeConnectionFlowAccessor) (Object) connection).cio$setFlow(Optional.empty());
                had = true;
            }
        }
        if (Mods.PIPES_N_PHYSICS.present()) {
            had |= PipesNPhysicsPipeContent.clear(pipe);
        }
        if (had) {
            if (level.getBlockEntity(pos) instanceof SmartBlockEntity smart) {
                smart.notifyUpdate();
            }
            if (level.random.nextInt(3) == 0) {
                level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }

    /** A venter and the venters chained to it along its duct drop their air and expect {@code hot} air next. */
    private static void flushVenter(ServerLevel level, AirconVenterBlockEntity venter, boolean hot, Set<BlockPos> done) {
        if (!done.add(venter.getBlockPos())) {
            return;
        }
        venter.purgeAir(hot, level.getGameTime());
        BlockState state = venter.getBlockState();
        if (!(state.getBlock() instanceof AirconVenterBlock)) {
            return;
        }
        Direction east = AirconVenterBlock.rotate(Direction.EAST, state.getValue(AirconVenterBlock.FACING));
        for (Direction along : new Direction[] {east, east.getOpposite()}) {
            BlockPos pos = venter.getBlockPos();
            for (int i = 1; i < AirconVenterAssembly.MAX_CHAIN; i++) {
                pos = pos.relative(along);
                if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof AirconVenterBlockEntity next)
                        || !AirconVenterAssembly.sameOrientation(next.getBlockState(), state)) {
                    break;
                }
                if (done.add(pos)) {
                    next.purgeAir(hot, level.getGameTime());
                }
            }
        }
    }
}
