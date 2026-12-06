package com.cio.createinteroperable.fairylights.cpg;

import com.cio.createinteroperable.fairylights.FairyLightsKnots;
import com.cio.createinteroperable.fairylights.FairyLightsLamps;
import com.cio.createinteroperable.pole.PoleLighting;
import com.cio.createinteroperable.pole.UtilityPoleNodes;
import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.fairylights.FairyLightsReadouts;
import com.cio.createinteroperable.fairylights.FairyLightsString;
import com.cio.createinteroperable.fairylights.FairyLightsStrings;
import com.cio.createinteroperable.pole.cpg.CpgUtilityPoleBlock;
import com.cio.createinteroperable.pole.cpg.CpgUtilityPoleBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.PowerGrid;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Fairy Lights hanging lights on Power Grid, for now only where a string end is knotted to a CPG
 * Utility Pole (user, 2026-11-24). Built as close as possible to Power Grid's own String Light Cord
 * ({@code StringLightCordEntity.makeWire}, PG 0.6.2):
 * <ul>
 *   <li>Two conductors run the string, A1-A2 and B1-B2, between the knots' terminals on the two
 *   poles ({@link CpgUtilityPoleBlockEntity#FAIRY_LIGHTS_A} / {@code _B}); copper cord resistance
 *   (0.0015 ohm per item, 0.5 items per metre).</li>
 *   <li>The lamps are lumped at the ends, half across A-B at each pole, 2R/n each (Power Grid: two
 *   {@code makeSimpleConnection}s of {@code 2 * 4608 / itemCount}). With only one end on a pole,
 *   all of them sit there.</li>
 *   <li>The filament is Power Grid's: per lamp {@code T += (P - 0.0019444 T) * 0.05 / 5e-4} each
 *   tick, brightness {@code (T - 600) / 800}. It lights at {@link #LIT_BRIGHTNESS}; it burns out
 *   (drops as an item, as Power Grid's cord does when it overheats) at {@link #BURN_KELVIN}, 1.5 x the
 *   rated voltage held, not Power Grid's 1800 K.</li>
 * </ul>
 * Lamps are rated S1 at Power Grid's line voltage ({@link FairyLightsLamps#pgRatedVolts()}): 3 W
 * there, so the filament runs about where Power Grid's own string light does. Strings sharing a
 * pole share its knot terminals, so power passes on from pole to pole; a knot that is some string's
 * origin is fed from its column BASE's streetlighting pins (user option b). A string switched off keeps
 * its conductors but has no lamps. Wires are made like the risers' (not saved; checked every
 * {@link #UPKEEP_EVERY} ticks). Only while "Enforce Fairy Lights hanging lights power need" is on.
 */
public final class FairyLightsPg {
    private static final int UPKEEP_EVERY = 20;
    private static final long LIVE_WITHIN = 40;
    /** Power Grid's copper cord: 0.0015 ohm per item, 0.5 items per metre. */
    private static final double CONDUCTOR_OHMS_PER_METRE = 0.0015 * 0.5;
    /** Power Grid's String Light filament. */
    private static final double DISSIPATION = 0.0019444445, THERMAL_MASS = 5.0E-4, TICK = 0.05;
    /**
     * Burns out where a lamp held at {@link FairyLightsLamps#BURN_FRACTION} of its rated voltage would settle
     * (power x 2.25, so the filament x 2.25), the same 1.5 x margin as on Electro Energetics. Power Grid's own
     * String Light burns at 1800 K, only about 8 % over its rating; kept its warm-up, glow and cool-down only.
     */
    private static final double BURN_KELVIN = FairyLightsLamps.BURN_FRACTION * FairyLightsLamps.BURN_FRACTION
            * FairyLightsLamps.WATTS / DISSIPATION;
    /** A string lights once its filament reaches this brightness. */
    private static final double LIT_BRIGHTNESS = 0.6;

    /** What one string has laid. */
    private static final class Laid {
        String signature = "";
        final List<ElectricWire> wires = new ArrayList<>();
        final List<ElectricWire> lamps = new ArrayList<>();
        int count;
        double kelvin;
        boolean burnt;
    }

    private static final Map<Level, Map<UUID, Laid>> LAID = Collections.synchronizedMap(new WeakHashMap<>());

    /** A pole knot's feed from its column BASE's streetlighting pins. */
    private record Feed(BlockPos base, ElectricWire live, ElectricWire neutral) {
        boolean intact() {
            return live.getNetwork() != null && neutral.getNetwork() != null;
        }

        void remove() {
            live.remove();
            neutral.remove();
        }
    }

    private static final Map<Level, Map<BlockPos, Feed>> FEEDS = Collections.synchronizedMap(new WeakHashMap<>());
    /** The streetlighting pins' own contact resistance, as the pole's lever uses. */
    private static final float FEED_RESISTANCE = 0.01f;

    private FairyLightsPg() {
    }

    /** A string end here belongs to Power Grid: a CPG Utility Pole. */
    public static boolean isPowerGridEnd(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof CpgUtilityPoleBlock;
    }

    @Nullable
    private static CpgUtilityPoleBlockEntity poleAt(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CpgUtilityPoleBlockEntity pole ? pole : null;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !FairyLightsPower.requirePower()) {
            return;
        }
        Map<UUID, Laid> laid = LAID.computeIfAbsent(level, l -> new HashMap<>());
        if (level.getGameTime() % UPKEEP_EVERY == 0) {
            upkeep(level, laid);
        }
        for (Map.Entry<UUID, Laid> e : List.copyOf(laid.entrySet())) {
            filament(level, e.getKey(), e.getValue());
        }
    }

    private static void upkeep(ServerLevel level, Map<UUID, Laid> laid) {
        long now = level.getGameTime();
        Set<UUID> keep = new HashSet<>();
        Set<BlockPos> poleOrigins = new HashSet<>();
        for (FairyLightsStrings.Live s : FairyLightsStrings.in(level)) {
            if (now - s.seen > LIVE_WITHIN || s.from == null || s.to == null) {
                continue;
            }
            BlockPos e1 = s.fromEnd(), e2 = s.toEnd();
            CpgUtilityPoleBlockEntity pole1 = poleAt(level, e1), pole2 = poleAt(level, e2);
            if (e1.equals(e2) || (pole1 == null && pole2 == null)) {
                continue;
            }
            keep.add(s.id);
            if (pole1 != null) {
                poleOrigins.add(e1);
            }
            Laid l = laid.computeIfAbsent(s.id, id -> new Laid());
            int lamps = s.on ? Math.max(s.lamps, 0) : 0;
            String signature = e1 + "|" + e2 + "|" + (pole1 != null) + (pole2 != null) + "|" + lamps + "|" + Math.round(s.length() * 10)
                    + "|" + Math.round(FairyLightsLamps.pgRatedVolts());
            if (!signature.equals(l.signature) || !intact(l)) {
                unlay(l);
                lay(level, l, e1, pole1 != null, e2, pole2 != null, lamps, s.length());
                l.signature = signature;
            }
        }
        laid.entrySet().removeIf(e -> {
            if (keep.contains(e.getKey())) {
                return false;
            }
            unlay(e.getValue());
            FairyLightsPower.setPowered(level, e.getKey(), false);
            return true;
        });
        poleFeeds(level, poleOrigins);
    }

    /**
     * Pole feed (user option b): a knot that is some string's origin takes its column BASE's
     * streetlighting pins, pin 1 to A and pin 2 to B. Strings sharing the knot share it, and the
     * strings' conductors pass the power on to the next pole's knot.
     */
    private static void poleFeeds(ServerLevel level, Set<BlockPos> origins) {
        Map<BlockPos, Feed> feeds = FEEDS.computeIfAbsent(level, l -> new HashMap<>());
        feeds.entrySet().removeIf(e -> {
            BlockPos base = origins.contains(e.getKey()) ? FairyLightsKnots.columnBase(level, e.getKey()) : null;
            if (base != null && base.equals(e.getValue().base()) && e.getValue().intact()) {
                return false;
            }
            e.getValue().remove();
            return true;
        });
        for (BlockPos knot : origins) {
            if (feeds.containsKey(knot)) {
                continue;
            }
            BlockPos base = FairyLightsKnots.columnBase(level, knot);
            if (base == null || poleAt(level, base) == null) {
                continue;
            }
            try {
                BlockWireEndpoint pin1 = new BlockWireEndpoint(base, UtilityPoleNodes.poleTerminal(PoleLighting.PIN_1));
                BlockWireEndpoint pin2 = new BlockWireEndpoint(base, UtilityPoleNodes.poleTerminal(PoleLighting.PIN_2));
                if (!pin1.isValid(level) || !pin2.isValid(level) || !a(knot).isValid(level) || !b(knot).isValid(level)) {
                    continue;
                }
                ElectricWire live = GlobalElectricNetworks.makeSimpleConnection(level, pin1, a(knot), FEED_RESISTANCE);
                ElectricWire neutral = GlobalElectricNetworks.makeSimpleConnection(level, pin2, b(knot), FEED_RESISTANCE);
                if (live != null && neutral != null) {
                    feeds.put(knot, new Feed(base, live, neutral));
                } else {
                    if (live != null) {
                        live.remove();
                    }
                    if (neutral != null) {
                        neutral.remove();
                    }
                }
            } catch (RuntimeException e) {
                PowerGrid.LOGGER.error("Create Interoperable: failed to feed a Fairy Lights knot at {} from {}", knot, base, e);
            }
        }
    }

    private static BlockWireEndpoint a(BlockPos pos) {
        return new BlockWireEndpoint(pos, CpgUtilityPoleBlockEntity.FAIRY_LIGHTS_A);
    }

    private static BlockWireEndpoint b(BlockPos pos) {
        return new BlockWireEndpoint(pos, CpgUtilityPoleBlockEntity.FAIRY_LIGHTS_B);
    }

    private static void lay(ServerLevel level, Laid l, BlockPos e1, boolean pole1, BlockPos e2, boolean pole2, int lamps, double length) {
        double lamp = FairyLightsLamps.resistance(FairyLightsLamps.pgRatedVolts());
        try {
            if (pole1 && pole2) {
                float conductor = (float) Math.max(length * CONDUCTOR_OHMS_PER_METRE, 0.001);
                add(l.wires, GlobalElectricNetworks.makeSimpleConnection(level, a(e1), a(e2), conductor));
                add(l.wires, GlobalElectricNetworks.makeSimpleConnection(level, b(e1), b(e2), conductor));
                if (lamps > 0) {
                    float half = (float) (2 * lamp / lamps);
                    add(l.lamps, GlobalElectricNetworks.makeSimpleConnection(level, a(e1), b(e1), half));
                    add(l.lamps, GlobalElectricNetworks.makeSimpleConnection(level, a(e2), b(e2), half));
                }
            } else if (lamps > 0) {
                BlockPos at = pole1 ? e1 : e2;
                add(l.lamps, GlobalElectricNetworks.makeSimpleConnection(level, a(at), b(at), (float) (lamp / lamps)));
            }
        } catch (RuntimeException e) {
            PowerGrid.LOGGER.error("Create Interoperable: failed to wire a Fairy Lights string at {} - {}", e1, e2, e);
        }
        l.wires.addAll(l.lamps);
        l.count = l.lamps.isEmpty() ? 0 : lamps;
    }

    private static void add(List<ElectricWire> list, @Nullable ElectricWire wire) {
        if (wire != null) {
            list.add(wire);
        }
    }

    private static boolean intact(Laid l) {
        for (ElectricWire wire : l.wires) {
            if (wire.getNetwork() == null) {
                return false;
            }
        }
        return true;
    }

    private static void unlay(Laid l) {
        for (ElectricWire wire : l.wires) {
            wire.remove();
        }
        l.wires.clear();
        l.lamps.clear();
        l.count = 0;
        l.signature = "";
    }

    /** Power Grid's String Light filament, per lamp, every tick. */
    private static void filament(ServerLevel level, UUID id, Laid l) {
        double power = 0;
        for (ElectricWire wire : l.lamps) {
            power += wire.power();
        }
        double perLamp = l.count > 0 ? power / l.count : 0;
        if (!Double.isFinite(perLamp)) {
            perLamp = 0;
        }
        l.kelvin = Math.max(0, l.kelvin + (perLamp - DISSIPATION * l.kelvin) * TICK / THERMAL_MASS);
        double brightness = Mth.clamp((l.kelvin - 600) / 800, 0, 1);
        FairyLightsPower.setPowered(level, id, l.count > 0 && brightness >= LIT_BRIGHTNESS);
        FairyLightsStrings.Live live = FairyLightsStrings.get(level, id);
        if (live != null && live.from != null && live.to != null) {
            double rated = FairyLightsLamps.pgRatedVolts();
            double volts = Math.sqrt(Math.max(perLamp, 0) * FairyLightsLamps.resistance(rated));
            FairyLightsReadouts.put(level, id, new FairyLightsReadouts.Readout(live.fromEnd(), live.toEnd(), FairyLightsReadouts.Grid.PG,
                    FairyLightsReadouts.Wiring.PARALLEL, (float) volts, (float) rated, live.lamps, live.flames));
        }
        if (l.kelvin > BURN_KELVIN && !l.burnt) {
            burnOut(level, id, l);
        }
    }

    private static void burnOut(ServerLevel level, UUID id, Laid l) {
        FairyLightsStrings.Live live = FairyLightsStrings.get(level, id);
        FairyLightsString string = live == null ? null : live.handle();
        if (string == null) {
            return;
        }
        l.burnt = true;
        Vec3 mid = live.from.add(live.to).scale(0.5);
        level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.4f);
        string.cio$cut();
    }
}
