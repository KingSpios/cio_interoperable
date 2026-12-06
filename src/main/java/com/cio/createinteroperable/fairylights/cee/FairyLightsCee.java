package com.cio.createinteroperable.fairylights.cee;

import com.cio.createinteroperable.fairylights.FairyLightsKnots;
import com.cio.createinteroperable.fairylights.FairyLightsLamps;
import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.pole.cee.CeeUtilityPoleBlock;
import com.cio.createinteroperable.fairylights.FairyLightsNodesPacket;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.fairylights.FairyLightsReadouts;
import com.cio.createinteroperable.fairylights.FairyLightsString;
import com.cio.createinteroperable.fairylights.FairyLightsStrings;
import com.george_vi.electroenergetics.events.FinishElectricSimulationEvent;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNode;
import com.george_vi.electroenergetics.foundation.nodes.InWorldNodeConnection;
import com.george_vi.electroenergetics.simulation.SimulationResults;
import com.george_vi.electroenergetics.simulation.WireType;
import com.george_vi.electroenergetics.simulation.infrastructure.InWorldNodeData;
import com.george_vi.electroenergetics.simulation.infrastructure.InfrastructureSavedData;
import com.george_vi.electroenergetics.simulation.infrastructure.WireData;
import com.george_vi.electroenergetics.simulation.infrastructure.detached_nodes.DetachedNodeHelper;
import com.george_vi.electroenergetics.simulation.infrastructure.detached_nodes.DetachedNodeType;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fairy Lights hanging lights on Electro Energetics (user design, 2026-11-24).
 *
 * <p><b>Ends.</b> Every string end (the block its fastener point lies in: a fence or pole with a
 * knot, or a wall fastener) gets two fixed detached nodes, L and N, 1 px each, side by side
 * across the string with a 1 px gap, just under the knot ({@link #nodePoints}). Strings ending at
 * the same block share them. When the last string at an end breaks, its nodes go at once
 * ({@link #forgetGone}); with the option off, every node and hidden wire goes. Nothing is a device
 * and no block class is touched: detached nodes are Electro Energetics' own wire points that
 * belong to no block. Clients hide them unless an Electro Energetics wire spool is in hand.</p>
 *
 * <p><b>Wiring</b>, from the players' wires on those nodes (never the string's own hidden ones):
 * <ul>
 *   <li>{@link Mode#PARALLEL}: some end has both L and N wired. Hidden conductors L1-L2 and N1-N2
 *   run the string's length; the lamps are two halves crossing it, L1-N2 and L2-N1. Every lamp gets the line
 *   voltage, and the far end's pair feeds whatever else is wired or strung there.</li>
 *   <li>{@link Mode#SERIES}: no end has both, but each end has one. One hidden load, all the
 *   lamps in a row, runs from that node at one end to that node at the other.</li>
 *   <li>{@link Mode#NONE}: dark, no hidden wires.</li>
 * </ul>
 * A string switched off (Fairy Lights' own switch) keeps its conductors but has no lamp load.</p>
 *
 * <p><b>Pole feed</b> (user option b): an end that is some string's origin, knotted to an Electro
 * Energetics Utility Pole, is wired (hidden) to its column BASE's streetlighting pins, L to pin 1 and
 * N to pin 2. That counts as both wired, so those strings run parallel, and their far ends pass the
 * power on to the strings starting at the next pole.</p>
 *
 * <p><b>Rating</b> ({@link FairyLightsLamps}): S1, each lamp rated for the full line voltage
 * (300 V x {@code ceeFactor()}). Lit at {@link FairyLightsLamps#LIT_FRACTION} of it; above
 * {@link FairyLightsLamps#BURN_FRACTION} for {@link FairyLightsLamps#BURN_TICKS} ticks the string
 * burns out and drops.</p>
 *
 * <p>Runs in {@link FinishElectricSimulationEvent} (server thread, after each simulation, where
 * Electro Energetics itself breaks overheated wires): voltages every tick, upkeep every
 * {@link #UPKEEP_EVERY} ticks. Only while "Enforce Fairy Lights hanging lights power need" is on.</p>
 */
public final class FairyLightsCee {
    public enum Mode { NONE, PARALLEL, SERIES }

    /** L and N sit this far either side of the knot's centre line: 1 px nodes, 1 px apart. */
    static final double HALF_SPACING = 1 / 16.0;
    /** The knot's half size: 3 px on fences and poles, 2 px on a wall fastener. */
    private static final double FENCE_KNOT = 3 / 16.0, WALL_KNOT = 2 / 16.0;
    private static final int UPKEEP_EVERY = 20;
    /** A string that last ticked this long ago is not being laid out (unloaded or gone). */
    private static final long LIVE_WITHIN = 40;
    /** Strings and ends unused this long, in a fully loaded area, are retired. */
    private static final long RETIRE_AFTER = 200;

    private FairyLightsCee() {
    }

    private static InWorldNode node(int detachedId) {
        return DetachedNodeHelper.getFromId(detachedId);
    }

    private static BlockPos detachedPos() {
        return DetachedNodeHelper.getFromId(0).sourcePos();
    }

    // --- Events ----------------------------------------------------------

    @SubscribeEvent
    public static void onSimulation(FinishElectricSimulationEvent event) {
        ServerLevel level = event.level;
        FairyLightsCeeData data = FairyLightsCeeData.get(level);
        if (!FairyLightsPower.requirePower()) {
            FairyLightsStrings.drainGone(level);
            if (!data.isEmpty()) {
                clearAll(level, event.sd, data);
            }
            return;
        }
        forgetGone(level, event.sd, data);
        if (level.getGameTime() % UPKEEP_EVERY == 0) {
            upkeep(level, event.sd, data);
        }
        readLamps(level, event.results, data);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, nodesPacket(FairyLightsCeeData.get(player.serverLevel())));
        }
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, nodesPacket(FairyLightsCeeData.get(player.serverLevel())));
        }
    }

    private static FairyLightsNodesPacket nodesPacket(FairyLightsCeeData data) {
        List<Integer> ids = new ArrayList<>();
        for (FairyLightsCeeData.End end : data.ends.values()) {
            ids.add(end.live);
            ids.add(end.neutral);
        }
        return new FairyLightsNodesPacket(ids);
    }

    // --- Upkeep: nodes and hidden wires -----------------------------------

    private static void upkeep(ServerLevel level, InfrastructureSavedData sd, FairyLightsCeeData data) {
        long now = level.getGameTime();
        boolean endsChanged = false;
        Set<UUID> live = new HashSet<>();
        List<FairyLightsStrings.Live> strung = new ArrayList<>();
        Set<BlockPos> poleOrigins = new HashSet<>();
        // 1. Every string's two ends have their nodes.
        for (FairyLightsStrings.Live s : FairyLightsStrings.in(level)) {
            if (now - s.seen > LIVE_WITHIN || s.from == null || s.to == null) {
                continue;
            }
            BlockPos e1 = s.fromEnd(), e2 = s.toEnd();
            if (e1.equals(e2) || FairyLightsStrings.powerGridEnd.test(level, e1) || FairyLightsStrings.powerGridEnd.test(level, e2)) {
                continue; // a string with an end on a Power Grid pole is Power Grid's
            }
            FairyLightsCeeData.End had1 = data.ends.get(e1);
            endsChanged |= ensureEnd(level, sd, data, e1, s.from, s.to, now) != had1;
            FairyLightsCeeData.End had2 = data.ends.get(e2);
            endsChanged |= ensureEnd(level, sd, data, e2, s.to, s.from, now) != had2;
            live.add(s.id);
            strung.add(s);
            if (level.getBlockState(e1).getBlock() instanceof CeeUtilityPoleBlock) {
                poleOrigins.add(e1);
            }
        }
        // 2. A string's origin knotted to a Utility Pole takes the column's streetlighting pair (pole to pole: option b).
        for (Map.Entry<BlockPos, FairyLightsCeeData.End> e : data.ends.entrySet()) {
            if (level.isLoaded(e.getKey()) && poleFeed(level, sd, e.getKey(), e.getValue(), poleOrigins.contains(e.getKey()))) {
                data.setDirty();
            }
        }
        // 3. Each string's hidden wiring, from what is wired at its ends now.
        for (FairyLightsStrings.Live s : strung) {
            BlockPos e1 = s.fromEnd(), e2 = s.toEnd();
            FairyLightsCeeData.End n1 = data.ends.get(e1), n2 = data.ends.get(e2);
            if (n1 == null || n2 == null) {
                continue;
            }
            FairyLightsCeeData.Wiring w = data.strings.computeIfAbsent(s.id, id -> new FairyLightsCeeData.Wiring());
            w.end1 = e1;
            w.end2 = e2;
            w.seen = now;
            relay(sd, w, s, n1, n2);
            data.setDirty();
        }
        // Strings gone or long unloaded: take their hidden wires out once their area is loaded again.
        Iterator<Map.Entry<UUID, FairyLightsCeeData.Wiring>> strings = data.strings.entrySet().iterator();
        while (strings.hasNext()) {
            Map.Entry<UUID, FairyLightsCeeData.Wiring> e = strings.next();
            FairyLightsCeeData.Wiring w = e.getValue();
            if (!live.contains(e.getKey()) && now - w.seen > RETIRE_AFTER && active(level, w.end1) && active(level, w.end2)) {
                unlay(sd, w);
                strings.remove();
                FairyLightsPower.setPowered(level, e.getKey(), false);
                data.setDirty();
            }
        }
        // Ends no string uses any more: their nodes go, players' wires on them drop as items.
        Set<BlockPos> used = new HashSet<>();
        for (FairyLightsCeeData.Wiring w : data.strings.values()) {
            used.add(w.end1);
            used.add(w.end2);
        }
        Iterator<Map.Entry<BlockPos, FairyLightsCeeData.End>> ends = data.ends.entrySet().iterator();
        while (ends.hasNext()) {
            Map.Entry<BlockPos, FairyLightsCeeData.End> e = ends.next();
            if (used.contains(e.getKey())) {
                e.getValue().lastUsed = now;
            } else if (now - e.getValue().lastUsed > RETIRE_AFTER && active(level, e.getKey())) {
                retireNode(sd, e.getValue().live);
                retireNode(sd, e.getValue().neutral);
                ends.remove();
                endsChanged = true;
                data.setDirty();
            }
        }
        if (endsChanged) {
            PacketDistributor.sendToPlayersInDimension(level, nodesPacket(data));
        }
    }

    /**
     * Keeps an end's pole feed right: hidden wires from the column BASE's streetlighting pins (L to
     * {@code PIN_1}, N to {@code PIN_2}) while {@code wanted}, the column's BASE is an Electro
     * Energetics pole and its pins are registered. True if anything changed.
     */
    private static boolean poleFeed(ServerLevel level, InfrastructureSavedData sd, BlockPos pos, FairyLightsCeeData.End end, boolean wanted) {
        BlockPos base = wanted ? FairyLightsKnots.columnBase(level, pos) : null;
        if (base != null && (!(level.getBlockState(base).getBlock() instanceof CeeUtilityPoleBlock)
                || sd.getNodeData(new InWorldNode(PoleLighting.PIN_1, base)) == null
                || sd.getNodeData(new InWorldNode(PoleLighting.PIN_2, base)) == null)) {
            base = null;
        }
        if (base != null && base.equals(end.feedBase) && fedBy(sd, end, base)) {
            return false;
        }
        if (end.feedBase == null && base == null) {
            return false;
        }
        unfeed(sd, end);
        if (base != null) {
            joinFeed(sd, new InWorldNode(PoleLighting.PIN_1, base), node(end.live));
            joinFeed(sd, new InWorldNode(PoleLighting.PIN_2, base), node(end.neutral));
            end.feedBase = base;
        }
        return true;
    }

    private static boolean fedBy(InfrastructureSavedData sd, FairyLightsCeeData.End end, BlockPos base) {
        return joined(sd, new InWorldNode(PoleLighting.PIN_1, base), node(end.live))
                && joined(sd, new InWorldNode(PoleLighting.PIN_2, base), node(end.neutral));
    }

    private static boolean joined(InfrastructureSavedData sd, InWorldNode a, InWorldNode b) {
        InWorldNodeData da = sd.getNodeData(a), db = sd.getNodeData(b);
        return da != null && db != null && da.adjacency.containsKey(db.id);
    }

    private static void joinFeed(InfrastructureSavedData sd, InWorldNode pin, InWorldNode endNode) {
        if (!joined(sd, pin, endNode) && sd.getNodeData(pin) != null && sd.getNodeData(endNode) != null) {
            sd.connect(pin, endNode, WireData.ofLength(FairyLightsCeeWireTypes.CONDUCTOR.get(), 0.5));
        }
    }

    private static void unfeed(InfrastructureSavedData sd, FairyLightsCeeData.End end) {
        if (end.feedBase != null) {
            dropInternal(sd, new InWorldNode(PoleLighting.PIN_1, end.feedBase), node(end.live));
            dropInternal(sd, new InWorldNode(PoleLighting.PIN_2, end.feedBase), node(end.neutral));
            end.feedBase = null;
        }
    }

    /** Removes the wire between two nodes if it is one of CIO's hidden ones. */
    private static void dropInternal(InfrastructureSavedData sd, InWorldNode a, InWorldNode b) {
        InWorldNodeData da = sd.getNodeData(a), db = sd.getNodeData(b);
        if (da != null && db != null) {
            WireData there = da.adjacency.get(db.id);
            if (there != null && FairyLightsCeeWireTypes.isInternal(there.wireType())) {
                sd.removeConnectionNoDrops(new InWorldNodeConnection(a, b));
            }
        }
    }

    /** Whether the area around {@code pos} is fully loaded, so a missing string there really is gone. */
    private static boolean active(ServerLevel level, BlockPos pos) {
        return pos != null && level.isPositionEntityTicking(pos);
    }

    /** The end's two nodes, made (or remade, if Electro Energetics lost them) at the fastener point. */
    private static FairyLightsCeeData.End ensureEnd(ServerLevel level, InfrastructureSavedData sd, FairyLightsCeeData data,
                                                   BlockPos pos, Vec3 point, Vec3 toward, long now) {
        FairyLightsCeeData.End end = data.ends.get(pos);
        boolean intact = end != null && sd.getNodeData(node(end.live)) != null && sd.getNodeData(node(end.neutral)) != null;
        if (intact && end.layout == FairyLightsCeeData.End.LAYOUT) {
            end.lastUsed = now;
            return end;
        }
        Vec3[] at = nodePoints(level, pos, point, toward);
        InWorldNodeData live = sd.createDetachedNode(DetachedNodeType.FIXED, at[0]);
        InWorldNodeData neutral = sd.createDetachedNode(DetachedNodeType.FIXED, at[1]);
        if (intact) {
            // An end from before the side-by-side layout: the players' wires move onto the new nodes.
            moveWires(sd, end.live, live.node);
            moveWires(sd, end.neutral, neutral.node);
        }
        if (end != null) {
            retireNode(sd, end.live);
            retireNode(sd, end.neutral);
        }
        return data.newEnd(pos, live.node.id(), neutral.node.id(), now);
    }

    /**
     * Where an end's L and N go: side by side across the string (horizontally), {@link #HALF_SPACING}
     * either side, half a pixel clear of the knot's underside (of its top on a floor fastener), so
     * the 1 px nodes show outside the knot. Always inside the end's own block.
     */
    static Vec3[] nodePoints(ServerLevel level, BlockPos pos, Vec3 point, Vec3 toward) {
        double dx = toward.x - point.x, dz = toward.z - point.z, len = Math.hypot(dx, dz);
        Vec3 side = len < 1.0E-3 ? new Vec3(1, 0, 0) : new Vec3(-dz / len, 0, dx / len);
        BlockState state = level.getBlockState(pos);
        boolean wall = "fairylights".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
        double drop = (wall ? WALL_KNOT : FENCE_KNOT) + 0.5 / 16.0;
        boolean floor = wall && state.hasProperty(BlockStateProperties.FACING)
                && state.getValue(BlockStateProperties.FACING) == Direction.UP;
        Vec3 centre = point.add(0, floor ? drop : -drop, 0);
        return new Vec3[]{centre.add(side.scale(HALF_SPACING)), centre.subtract(side.scale(HALF_SPACING))};
    }

    /** Re-hangs the players' wires on detached node {@code fromId} onto {@code to}; CIO's hidden ones just go. */
    private static void moveWires(InfrastructureSavedData sd, int fromId, InWorldNode to) {
        InWorldNode from = node(fromId);
        InWorldNodeData data = sd.getNodeData(from);
        if (data == null) {
            return;
        }
        List<InWorldNode> others = new ArrayList<>();
        List<WireData> wires = new ArrayList<>();
        for (Int2ObjectMap.Entry<WireData> e : data.adjacency.int2ObjectEntrySet()) {
            InWorldNodeData neighbour = sd.getNodeData(e.getIntKey());
            if (neighbour != null) {
                others.add(neighbour.node);
                wires.add(e.getValue());
            }
        }
        for (int i = 0; i < others.size(); i++) {
            WireData w = wires.get(i);
            InWorldNode other = others.get(i);
            sd.removeConnectionNoDrops(new InWorldNodeConnection(from, other));
            InWorldNodeData target = sd.getNodeData(to), otherData = sd.getNodeData(other);
            if (!FairyLightsCeeWireTypes.isInternal(w.wireType()) && target != null && otherData != null
                    && !other.equals(to) && !target.adjacency.containsKey(otherData.id)) {
                sd.connect(to, other, new WireData(w.wireType(), w.temperature(), new ArrayList<>(w.attachments()), w.length));
            }
        }
    }

    /** Strings broken, cut or removed since last tick: their hidden wires go, and so do ends no other string uses. */
    private static void forgetGone(ServerLevel level, InfrastructureSavedData sd, FairyLightsCeeData data) {
        List<UUID> gone = FairyLightsStrings.drainGone(level);
        if (gone.isEmpty()) {
            return;
        }
        Set<BlockPos> touched = new HashSet<>();
        for (UUID id : gone) {
            FairyLightsCeeData.Wiring w = data.strings.remove(id);
            FairyLightsPower.setPowered(level, id, false);
            if (w != null) {
                unlay(sd, w);
                touched.add(w.end1);
                touched.add(w.end2);
                data.setDirty();
            }
        }
        Set<BlockPos> used = new HashSet<>();
        for (FairyLightsCeeData.Wiring w : data.strings.values()) {
            used.add(w.end1);
            used.add(w.end2);
        }
        long now = level.getGameTime();
        for (FairyLightsStrings.Live s : FairyLightsStrings.in(level)) {
            if (now - s.seen <= LIVE_WITHIN && s.from != null && s.to != null) {
                used.add(s.fromEnd());
                used.add(s.toEnd());
            }
        }
        boolean endsChanged = false;
        for (BlockPos pos : touched) {
            FairyLightsCeeData.End end = pos == null || used.contains(pos) ? null : data.ends.remove(pos);
            if (end != null) {
                retireNode(sd, end.live);
                retireNode(sd, end.neutral);
                endsChanged = true;
            }
        }
        if (endsChanged) {
            data.setDirty();
            PacketDistributor.sendToPlayersInDimension(level, nodesPacket(data));
        }
    }

    /** The option is off: every hidden wire and every end node goes (players' wires on them drop as items). */
    private static void clearAll(ServerLevel level, InfrastructureSavedData sd, FairyLightsCeeData data) {
        for (FairyLightsCeeData.Wiring w : data.strings.values()) {
            unlay(sd, w);
        }
        data.strings.clear();
        for (FairyLightsCeeData.End end : data.ends.values()) {
            retireNode(sd, end.live);
            retireNode(sd, end.neutral);
        }
        data.ends.clear();
        data.setDirty();
        PacketDistributor.sendToPlayersInDimension(level, nodesPacket(data));
    }

    /** Takes a node out: CIO's hidden wires vanish, players' wires drop as items. */
    private static void retireNode(InfrastructureSavedData sd, int detachedId) {
        InWorldNode node = node(detachedId);
        InWorldNodeData data = sd.getNodeData(node);
        if (data == null) {
            return;
        }
        List<InWorldNodeConnection> wires = new ArrayList<>();
        List<Boolean> internal = new ArrayList<>();
        for (Int2ObjectMap.Entry<WireData> e : data.adjacency.int2ObjectEntrySet()) {
            InWorldNodeData neighbour = sd.getNodeData(e.getIntKey());
            if (neighbour != null) {
                wires.add(new InWorldNodeConnection(node, neighbour.node));
                internal.add(FairyLightsCeeWireTypes.isInternal(e.getValue().wireType()));
            }
        }
        for (int i = 0; i < wires.size(); i++) {
            if (internal.get(i)) {
                sd.removeConnectionNoDrops(wires.get(i));
            } else {
                sd.removeAndDropConnection(wires.get(i));
            }
        }
        sd.removeNode(node);
    }

    /** Whether node {@code detachedId} has a wire other than string {@code w}'s own hidden ones. */
    private static boolean fed(InfrastructureSavedData sd, FairyLightsCeeData.Wiring w, int detachedId) {
        InWorldNodeData data = sd.getNodeData(node(detachedId));
        if (data == null) {
            return false;
        }
        for (Int2ObjectMap.Entry<WireData> e : data.adjacency.int2ObjectEntrySet()) {
            InWorldNodeData neighbour = sd.getNodeData(e.getIntKey());
            if (neighbour == null) {
                continue;
            }
            InWorldNode other = neighbour.node;
            if (!DetachedNodeHelper.isDetached(other)) {
                return true;
            }
            boolean own = false;
            for (FairyLightsCeeData.Internal wire : w.internal) {
                if (wire.joins(detachedId, other.id())) {
                    own = true;
                    break;
                }
            }
            if (!own) {
                return true;
            }
        }
        return false;
    }

    private record Planned(int a, int b, WireType type, double length) {
    }

    /** Works out the string's wiring from what is wired at its ends, and relays it if that changed. */
    private static void relay(InfrastructureSavedData sd, FairyLightsCeeData.Wiring w, FairyLightsStrings.Live s,
                              FairyLightsCeeData.End n1, FairyLightsCeeData.End n2) {
        boolean l1 = fed(sd, w, n1.live), m1 = fed(sd, w, n1.neutral);
        boolean l2 = fed(sd, w, n2.live), m2 = fed(sd, w, n2.neutral);
        Mode mode;
        int t1 = -1, t2 = -1;
        if ((l1 && m1) || (l2 && m2)) {
            mode = Mode.PARALLEL;
        } else if ((l1 || m1) && (l2 || m2)) {
            mode = Mode.SERIES;
            t1 = l1 ? n1.live : n1.neutral;
            t2 = l2 ? n2.live : n2.neutral;
        } else {
            mode = Mode.NONE;
        }
        int lamps = s.on ? Math.max(s.lamps, 0) : 0;
        double length = Math.max(s.length(), 0.5);
        double lamp = FairyLightsLamps.resistance(FairyLightsLamps.ceeRatedVolts());
        List<Planned> plan = new ArrayList<>();
        switch (mode) {
            case PARALLEL -> {
                plan.add(new Planned(n1.live, n2.live, FairyLightsCeeWireTypes.CONDUCTOR.get(), length));
                plan.add(new Planned(n1.neutral, n2.neutral, FairyLightsCeeWireTypes.CONDUCTOR.get(), length));
                if (lamps > 0) {
                    // Half the lamps each way, in parallel: 2R/n each, R/n together. They cross the string
                    // (L1-N2, L2-N1) rather than sit across one end's pair, because strings sharing an end
                    // share its pair and Electro Energetics joins two nodes with one wire only.
                    double half = 2 * lamp / lamps;
                    plan.add(new Planned(n1.live, n2.neutral, FairyLightsCeeWireTypes.LAMPS.get(), half));
                    plan.add(new Planned(n2.live, n1.neutral, FairyLightsCeeWireTypes.LAMPS.get(), half));
                }
            }
            case SERIES -> {
                if (lamps > 0) {
                    plan.add(new Planned(t1, t2, FairyLightsCeeWireTypes.LAMPS.get(), lamps * lamp));
                }
            }
            case NONE -> {
            }
        }
        StringBuilder signature = new StringBuilder(mode.name());
        for (Planned p : plan) {
            signature.append(';').append(p.a()).append('-').append(p.b()).append('@').append(Math.round(p.length() * 100));
        }
        if (signature.toString().equals(w.signature)) {
            return;
        }
        unlay(sd, w);
        for (Planned p : plan) {
            InWorldNodeData a = sd.getNodeData(node(p.a())), b = sd.getNodeData(node(p.b()));
            if (a == null || b == null || a.adjacency.containsKey(b.id)) {
                continue; // a player's own wire already joins them: leave it be
            }
            sd.connect(node(p.a()), node(p.b()), WireData.ofLength(p.type(), p.length()));
            w.internal.add(new FairyLightsCeeData.Internal(p.a(), p.b()));
        }
        w.mode = mode;
        w.terminal1 = t1;
        w.terminal2 = t2;
        w.lamps = lamps;
        w.signature = signature.toString();
    }

    /** Takes out every hidden wire CIO laid in this string. */
    private static void unlay(InfrastructureSavedData sd, FairyLightsCeeData.Wiring w) {
        for (FairyLightsCeeData.Internal wire : w.internal) {
            InWorldNodeData a = sd.getNodeData(node(wire.a())), b = sd.getNodeData(node(wire.b()));
            if (a != null && b != null) {
                WireData there = a.adjacency.get(b.id);
                if (there != null && FairyLightsCeeWireTypes.isInternal(there.wireType())) {
                    sd.removeConnectionNoDrops(new InWorldNodeConnection(node(wire.a()), node(wire.b())));
                }
            }
        }
        w.internal.clear();
        w.signature = "";
        w.mode = Mode.NONE;
    }

    // --- Every tick: what the lamps get -----------------------------------

    private static void readLamps(ServerLevel level, SimulationResults results, FairyLightsCeeData data) {
        double rated = FairyLightsLamps.ceeRatedVolts();
        BlockPos at = detachedPos();
        for (Map.Entry<UUID, FairyLightsCeeData.Wiring> e : data.strings.entrySet()) {
            FairyLightsCeeData.Wiring w = e.getValue();
            double volts = 0;
            if (w.lamps > 0 && w.mode == Mode.PARALLEL) {
                FairyLightsCeeData.End n1 = data.ends.get(w.end1), n2 = data.ends.get(w.end2);
                if (n1 != null && n2 != null) {
                    volts = (Math.abs(results.getVoltageAt(at, n1.live, n2.neutral))
                            + Math.abs(results.getVoltageAt(at, n2.live, n1.neutral))) / 2;
                }
            } else if (w.lamps > 0 && w.mode == Mode.SERIES) {
                volts = Math.abs(results.getVoltageAt(at, w.terminal1, w.terminal2)) / w.lamps;
            }
            if (!Double.isFinite(volts)) {
                volts = 0;
            }
            FairyLightsPower.setPowered(level, e.getKey(), volts >= FairyLightsLamps.LIT_FRACTION * rated);
            FairyLightsStrings.Live live = FairyLightsStrings.get(level, e.getKey());
            if (live != null && level.getGameTime() - live.seen <= LIVE_WITHIN && w.end1 != null && w.end2 != null) {
                FairyLightsReadouts.put(level, e.getKey(), new FairyLightsReadouts.Readout(w.end1, w.end2, FairyLightsReadouts.Grid.CEE,
                        switch (w.mode) {
                            case PARALLEL -> FairyLightsReadouts.Wiring.PARALLEL;
                            case SERIES -> FairyLightsReadouts.Wiring.SERIES;
                            case NONE -> FairyLightsReadouts.Wiring.NONE;
                        }, (float) volts, (float) rated, live.lamps, live.flames));
            }
            if (volts > FairyLightsLamps.BURN_FRACTION * rated) {
                if (++w.overVolted >= FairyLightsLamps.BURN_TICKS && !w.burnt) {
                    burnOut(level, e.getKey(), w);
                }
            } else {
                w.overVolted = 0;
            }
        }
    }

    /** Over-volted too long: the string burns out and drops, as Power Grid's own cord does when it overheats. */
    private static void burnOut(ServerLevel level, UUID id, FairyLightsCeeData.Wiring w) {
        FairyLightsStrings.Live live = FairyLightsStrings.get(level, id);
        FairyLightsString string = live == null ? null : live.handle();
        if (string == null) {
            return;
        }
        w.burnt = true;
        Vec3 mid = live.from.add(live.to).scale(0.5);
        level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.4f);
        string.cio$cut();
    }
}
