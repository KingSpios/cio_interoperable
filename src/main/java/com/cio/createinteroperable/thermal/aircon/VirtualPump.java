package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.compat.Mods;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.PipeConnection;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import net.createmod.catnip.data.Iterate;
import net.createmod.catnip.data.Pair;
import net.createmod.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lets a machine port act as a Create Mechanical Pump on plain Create pipes, without being a pump block: the Aircon
 * Motor pushes cold air out of its cold port and pulls hot air in through its Hot Air Intake.
 *
 * <p>Create pipes only move fluid along pipes a pump has put pressure on; a pump does that by walking the pipes from
 * its face and adding pressure to every branch that reaches an endpoint ({@code PumpBlockEntity#distributePressureTo},
 * which {@link #distribute} follows step for step). Create wipes all pressure on a network whenever the network
 * changes and asks the real pumps on it to add theirs again; it doesn't know about this one, so {@link #maintain}
 * checks each call whether the pressure is still there and re-adds it when it has been wiped. Switching off wipes
 * the network the same way Create does, so the real pumps on it re-add theirs.</p>
 *
 * <p>Not used with Create: Pipes n Physics installed: it replaces Create's pipe flow, and the motor drives its solver
 * instead ({@code PipesNPhysicsAirconPressure}).</p>
 */
public final class VirtualPump {
    private final boolean pull;
    /** The pressure currently added on the network (0 = none). */
    private float applied;

    /** @param pull true to pull fluid in through the port (a pump's back), false to push it out (a pump's front). */
    public VirtualPump(boolean pull) {
        this.pull = pull;
    }

    /** Whether this build should pump on plain Create pipes at all. */
    public static boolean enabled() {
        return !Mods.PIPES_N_PHYSICS.present();
    }

    /**
     * Keeps {@code pressure} (Create's pump scale: a pump's RPM; flow is {@code pressure / 2} mB/t) on the pipes
     * attached to {@code port} through face {@code side}, or takes it off when {@code pressure} is 0.
     */
    public void maintain(ServerLevel level, BlockPos port, Direction side, float pressure) {
        BlockPos pipePos = port.relative(side);
        FluidTransportBehaviour pipe = level.isLoaded(pipePos) ? FluidPropagator.getPipe(level, pipePos) : null;
        if (pressure <= 0f) {
            if (applied > 0f) {
                applied = 0f;
                if (pipe != null) {
                    FluidPropagator.propagateChangedPipe(level, pipePos, level.getBlockState(pipePos));
                }
            }
            return;
        }
        if (pipe == null) {
            applied = 0f;
            return;
        }
        if (applied > 0f && Math.abs(applied - pressure) > 0.5f) {
            // A different strength: clear the network (real pumps re-add theirs) and add the new one next call.
            applied = 0f;
            FluidPropagator.propagateChangedPipe(level, pipePos, level.getBlockState(pipePos));
            return;
        }
        if (applied > 0f && portPressure(pipe, side.getOpposite()) + 0.01f >= applied) {
            return; // still in place
        }
        distribute(level, port, side, pressure);
        applied = pressure;
    }

    /** The pressure on the pipe's connection facing the port, in the direction this pump drives it. */
    private float portPressure(FluidTransportBehaviour pipe, Direction towardPort) {
        PipeConnection connection = pipe.getConnection(towardPort);
        if (connection == null) {
            return 0f;
        }
        // Seen from the pipe, a pushing port is an inbound source, a pulling port an outward target.
        return connection.getPressure().get(!pull);
    }

    /** {@code PumpBlockEntity#distributePressureTo}, from {@code port}'s face {@code side}. */
    private void distribute(Level level, BlockPos port, Direction side, float pressure) {
        BlockFace start = new BlockFace(port, side);
        Set<BlockFace> targets = new HashSet<>();
        Map<BlockPos, Pair<Integer, Map<Direction, Boolean>>> pipeGraph = new HashMap<>();

        if (!pull) {
            FluidPropagator.resetAffectedFluidNetworks(level, port, side.getOpposite());
        }

        if (!hasReachedValidEndpoint(level, start)) {
            pipeGraph.computeIfAbsent(port, $ -> Pair.of(0, new IdentityHashMap<>())).getSecond().put(side, pull);
            pipeGraph.computeIfAbsent(start.getConnectedPos(), $ -> Pair.of(1, new IdentityHashMap<>()))
                    .getSecond().put(side.getOpposite(), !pull);

            List<Pair<Integer, BlockPos>> frontier = new ArrayList<>();
            Set<BlockPos> visited = new HashSet<>();
            // As far as the line's own pipe walk reaches (AirconNetwork), not Create's pump range (16 by default): every
            // venter the unit feeds shows its pipes carrying the air.
            int maxDistance = Math.max(FluidPropagator.getPumpRange(), AirconNetwork.MAX_PIPES);
            frontier.add(Pair.of(1, start.getConnectedPos()));

            while (!frontier.isEmpty()) {
                Pair<Integer, BlockPos> entry = frontier.remove(0);
                int distance = entry.getFirst();
                BlockPos currentPos = entry.getSecond();
                if (!level.isLoaded(currentPos) || !visited.add(currentPos)) {
                    continue;
                }
                BlockState currentState = level.getBlockState(currentPos);
                FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, currentPos);
                if (pipe == null) {
                    continue;
                }
                for (Direction face : FluidPropagator.getPipeConnections(currentState, pipe)) {
                    BlockFace blockFace = new BlockFace(currentPos, face);
                    BlockPos connectedPos = blockFace.getConnectedPos();
                    if (!level.isLoaded(connectedPos) || blockFace.isEquivalent(start)) {
                        continue;
                    }
                    if (hasReachedValidEndpoint(level, blockFace)) {
                        pipeGraph.computeIfAbsent(currentPos, $ -> Pair.of(distance, new IdentityHashMap<>()))
                                .getSecond().put(face, pull);
                        targets.add(blockFace);
                        continue;
                    }
                    FluidTransportBehaviour next = FluidPropagator.getPipe(level, connectedPos);
                    if (next == null || level.getBlockEntity(connectedPos) instanceof PumpBlockEntity
                            || visited.contains(connectedPos)) {
                        continue;
                    }
                    if (distance + 1 >= maxDistance) {
                        pipeGraph.computeIfAbsent(currentPos, $ -> Pair.of(distance, new IdentityHashMap<>()))
                                .getSecond().put(face, pull);
                        targets.add(blockFace);
                        continue;
                    }
                    pipeGraph.computeIfAbsent(currentPos, $ -> Pair.of(distance, new IdentityHashMap<>()))
                            .getSecond().put(face, pull);
                    pipeGraph.computeIfAbsent(connectedPos, $ -> Pair.of(distance + 1, new IdentityHashMap<>()))
                            .getSecond().put(face.getOpposite(), !pull);
                    frontier.add(Pair.of(distance + 1, connectedPos));
                }
            }
        }

        Map<Integer, Set<BlockFace>> validFaces = new HashMap<>();
        searchForEndpointRecursively(pipeGraph, targets, validFaces, new BlockFace(start.getPos(), start.getOppositeFace()));

        for (Set<BlockFace> set : validFaces.values()) {
            int parallelBranches = Math.max(1, set.size() - 1);
            for (BlockFace face : set) {
                BlockPos pipePos = face.getPos();
                if (pipePos.equals(port)) {
                    continue;
                }
                Boolean inbound = pipeGraph.get(pipePos).getSecond().get(face.getFace());
                FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pipePos);
                if (pipe == null || inbound == null) {
                    continue;
                }
                pipe.addPressure(face.getFace(), inbound, pressure / parallelBranches);
            }
        }
    }

    private boolean searchForEndpointRecursively(Map<BlockPos, Pair<Integer, Map<Direction, Boolean>>> pipeGraph,
                                                 Set<BlockFace> targets, Map<Integer, Set<BlockFace>> validFaces,
                                                 BlockFace currentFace) {
        BlockPos currentPos = currentFace.getPos();
        if (!pipeGraph.containsKey(currentPos)) {
            return false;
        }
        Pair<Integer, Map<Direction, Boolean>> pair = pipeGraph.get(currentPos);
        int distance = pair.getFirst();
        boolean atLeastOneBranchSuccessful = false;
        for (Direction nextFacing : Iterate.directions) {
            if (nextFacing == currentFace.getFace()) {
                continue;
            }
            Map<Direction, Boolean> map = pair.getSecond();
            if (!map.containsKey(nextFacing)) {
                continue;
            }
            BlockFace localTarget = new BlockFace(currentPos, nextFacing);
            if (targets.contains(localTarget)) {
                validFaces.computeIfAbsent(distance, $ -> new HashSet<>()).add(localTarget);
                atLeastOneBranchSuccessful = true;
                continue;
            }
            if (map.get(nextFacing) != pull) {
                continue;
            }
            if (!searchForEndpointRecursively(pipeGraph, targets, validFaces,
                    new BlockFace(currentPos.relative(nextFacing), nextFacing.getOpposite()))) {
                continue;
            }
            validFaces.computeIfAbsent(distance, $ -> new HashSet<>()).add(localTarget);
            atLeastOneBranchSuccessful = true;
        }
        if (atLeastOneBranchSuccessful) {
            validFaces.computeIfAbsent(distance, $ -> new HashSet<>()).add(currentFace);
        }
        return atLeastOneBranchSuccessful;
    }

    /** {@code PumpBlockEntity#hasReachedValidEndpoint}: a pump facing the other way, a tank / machine, or an open end. */
    private boolean hasReachedValidEndpoint(Level level, BlockFace blockFace) {
        BlockPos connectedPos = blockFace.getConnectedPos();
        BlockState connectedState = level.getBlockState(connectedPos);
        BlockEntity blockEntity = level.getBlockEntity(connectedPos);
        Direction face = blockFace.getFace();
        if (PumpBlock.isPump(connectedState) && connectedState.getValue(PumpBlock.FACING).getAxis() == face.getAxis()
                && blockEntity instanceof PumpBlockEntity pumpBE) {
            boolean front = connectedState.getValue(PumpBlock.FACING) == blockFace.getOppositeFace();
            return pumpBE.isPullingOnSide(front) != pull;
        }
        FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, connectedPos);
        if (pipe != null && pipe.canHaveFlowToward(connectedState, blockFace.getOppositeFace())) {
            return false;
        }
        if (blockEntity != null
                && level.getCapability(Capabilities.FluidHandler.BLOCK, connectedPos, face.getOpposite()) != null) {
            return true;
        }
        return FluidPropagator.isOpenEnd(level, blockFace.getPos(), face);
    }
}
