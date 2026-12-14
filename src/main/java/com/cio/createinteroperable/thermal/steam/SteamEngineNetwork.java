package com.cio.createinteroperable.thermal.steam;

import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.tank.BoilerData;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Steam Engines on a Steam-Outlet-fed pipe ({@link SteamEnginePipeBlock}):
 * which boilers an engine draws from, and how much power it gets.
 *
 * <p>Direct transfer, no steam consumed: the engine counts as an attached engine
 * of every boiler its pipe network reaches through a Steam Outlet, so Create's
 * own boiler maths decides the power. The engine's one engine of load is split
 * across those boilers in proportion to their heat level (two equal boilers take
 * half each) and recorded in each boiler's {@link RemoteEngineLedger}, which
 * makes on-tank engines, outlets and other remote engines share the heat. Each
 * share is also scaled by that boiler's Steam Outlet valve (closed = no draw),
 * and the engine gets {@link #TRANSMISSION_EFFICIENCY} of what it draws.</p>
 *
 * <p>The pipe walk is cached per connector and redone every
 * {@link #RESOLVE_INTERVAL_TICKS}; per tick an engine only reads the cached
 * outlets and their boilers.</p>
 */
public final class SteamEngineNetwork {
    /** 10% transmission loss for an engine fed through pipes instead of sitting on the boiler. */
    public static final float TRANSMISSION_EFFICIENCY = 0.9f;

    /**
     * Below this a Steam Outlet valve counts as closed and an engine as off.
     * Create spins an engine's shaft at its lowest speed step for ANY power
     * above zero, so a valve a sliver open (reads "0%") kept pipe engines
     * turning slowly (0.1.147 playtest). 0.5% is where both readouts round to 0%.
     */
    static final float OFF_THRESHOLD = 0.005f;

    static final int RESOLVE_INTERVAL_TICKS = 40;
    private static final int UNUSED_LINK_TICKS = 200;
    private static final int MAX_VISITED_CELLS = 512;

    /** A Steam Outlet the network reaches, and the tank cell it sits on. */
    private record Source(BlockPos outletPos, BlockPos tankPos) {
    }

    private static final class Link {
        List<Source> sources = List.of();
        /** False until the first walk. Not a sentinel time: {@code now - Long.MIN_VALUE} overflows, which kept 0.1.145 from ever walking. */
        boolean resolved;
        long resolvedAt;
        long lastUsed;
        int lastBoilers;
        float lastEfficiency;
    }

    /** What the engine on a connector last computed, for its goggle readout. */
    public record Readout(int outlets, int boilers, float efficiency) {
    }

    /** Per level, connector position -> its cached pipe walk. Levels are ticked on their own threads. */
    private static final Map<Level, Map<BlockPos, Link>> LINKS = Collections.synchronizedMap(new WeakHashMap<>());

    private SteamEngineNetwork() {
    }

    /**
     * The efficiency (0..1 of a full engine) for the engine at {@code enginePos}
     * mounted on the connector at {@code connectorPos}, recording its share in
     * every boiler it draws from. Called from the engine's own tick.
     */
    public static float engineEfficiency(Level level, BlockPos enginePos, BlockPos connectorPos) {
        long now = level.getGameTime();
        Link link = link(level, connectorPos, now);
        float efficiency = computeEfficiency(level, enginePos, link, now);
        if (efficiency < OFF_THRESHOLD) {
            efficiency = 0;
        }
        link.lastEfficiency = efficiency;
        return efficiency;
    }

    /** The goggle readout for the engine on {@code connectorPos}. */
    public static Readout readout(Level level, BlockPos connectorPos) {
        Link link = link(level, connectorPos, level.getGameTime());
        return new Readout(link.sources.size(), link.lastBoilers, link.lastEfficiency);
    }

    private static float computeEfficiency(Level level, BlockPos enginePos, Link link, long now) {
        Map<FluidTankBlockEntity, Float> valves = new IdentityHashMap<>();
        for (Source source : link.sources) {
            if (!level.isLoaded(source.outletPos) || !(level.getBlockEntity(source.outletPos) instanceof SteamOutletBlockEntity outlet)) {
                continue;
            }
            float valve = outlet.getValveFraction();
            FluidTankBlockEntity controller = controllerAt(level, source.tankPos);
            if (valve < OFF_THRESHOLD || controller == null) {
                continue;
            }
            valves.merge(controller, valve, Math::max);
        }
        link.lastBoilers = valves.size();
        if (valves.isEmpty()) {
            return 0;
        }

        Map<FluidTankBlockEntity, Float> weights = new IdentityHashMap<>();
        float totalWeight = 0;
        for (FluidTankBlockEntity controller : valves.keySet()) {
            float weight = heatWeight(controller);
            weights.put(controller, weight);
            totalWeight += weight;
        }

        float efficiency = 0;
        for (Map.Entry<FluidTankBlockEntity, Float> entry : valves.entrySet()) {
            FluidTankBlockEntity controller = entry.getKey();
            float share = totalWeight > 0 ? weights.get(controller) / totalWeight : 1f / valves.size();
            float draw = share * entry.getValue();
            if (draw <= 0) {
                continue;
            }
            BoilerData boiler = controller.boiler;
            if (!level.isClientSide) {
                // Server only; the client boiler gets the totals synced (FluidTankBoilerSyncMixin).
                ((RemoteEngineLedger) boiler).createinteroperable$putRemoteShare(enginePos, draw, now);
            }
            efficiency += draw * Mth.clamp(boiler.getEngineEfficiency(controller.getTotalTankSize()), 0, 1);
        }
        return Mth.clamp(efficiency, 0, 1) * TRANSMISSION_EFFICIENCY;
    }

    /**
     * A boiler the connector reaches, or null when it reaches none. Create's own
     * engine tick stops the engine when its tank is null; this keeps it running
     * so {@link #engineEfficiency} decides the actual power.
     */
    @Nullable
    public static FluidTankBlockEntity representativeTank(Level level, BlockPos connectorPos) {
        for (Source source : link(level, connectorPos, level.getGameTime()).sources) {
            FluidTankBlockEntity controller = controllerAt(level, source.tankPos);
            if (controller != null) {
                return controller;
            }
        }
        return null;
    }

    /** How hard a boiler can push, for splitting an engine's load: its effective heat level. */
    private static float heatWeight(FluidTankBlockEntity controller) {
        BoilerData boiler = controller.boiler;
        int size = controller.getTotalTankSize();
        if (boiler.isPassive(size)) {
            return 1 / 8f;
        }
        return Math.min(boiler.activeHeat,
                Math.min(boiler.getMaxHeatLevelForWaterSupply(), boiler.getMaxHeatLevelForBoilerSize(size)));
    }

    @Nullable
    private static FluidTankBlockEntity controllerAt(Level level, BlockPos tankPos) {
        if (level.isLoaded(tankPos) && level.getBlockEntity(tankPos) instanceof FluidTankBlockEntity tank) {
            FluidTankBlockEntity controller = tank.getControllerBE();
            if (controller != null && controller.boiler != null) {
                return controller;
            }
        }
        return null;
    }

    private static Link link(Level level, BlockPos connectorPos, long now) {
        Map<BlockPos, Link> links = LINKS.computeIfAbsent(level, l -> new HashMap<>());
        Link link = links.computeIfAbsent(connectorPos.immutable(), p -> new Link());
        // Staggered by position so a row of engines doesn't re-walk on the same tick.
        long stagger = Math.floorMod(connectorPos.asLong(), RESOLVE_INTERVAL_TICKS);
        if (!link.resolved || now - link.resolvedAt >= RESOLVE_INTERVAL_TICKS + stagger || now < link.resolvedAt) {
            link.sources = walk(level, connectorPos);
            link.resolved = true;
            link.resolvedAt = now;
            if ((now & 63) == 0) {
                links.values().removeIf(other -> now - other.lastUsed > UNUSED_LINK_TICKS);
            }
        }
        link.lastUsed = now;
        return link;
    }

    /** Every Steam Outlet the pipe network around {@code start} is fed by (an outlet feeds the pipe above it). */
    private static List<Source> walk(Level level, BlockPos start) {
        List<Source> sources = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        Deque<BlockPos> frontier = new ArrayDeque<>();
        frontier.add(start);
        while (!frontier.isEmpty() && visited.size() < MAX_VISITED_CELLS) {
            BlockPos pos = frontier.poll();
            if (!visited.add(pos) || !level.isLoaded(pos)) {
                continue;
            }
            FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, pos);
            if (pipe == null) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            for (Direction direction : FluidPropagator.getPipeConnections(state, pipe)) {
                BlockPos next = pos.relative(direction);
                if (!level.isLoaded(next)) {
                    continue;
                }
                if (direction == Direction.DOWN && level.getBlockState(next).getBlock() instanceof SteamOutletBlock) {
                    sources.add(new Source(next, next.below()));
                } else if (!visited.contains(next) && FluidPropagator.getPipe(level, next) != null) {
                    frontier.add(next);
                }
            }
        }
        return sources;
    }
}
