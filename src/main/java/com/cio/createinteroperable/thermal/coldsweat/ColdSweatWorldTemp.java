package com.cio.createinteroperable.thermal.coldsweat;

import com.cio.createinteroperable.compat.Mods;
import com.momosoftworks.coldsweat.api.registry.BlockTempRegistry;
import com.momosoftworks.coldsweat.api.temperature.modifier.BlockTempModifier;
import com.momosoftworks.coldsweat.api.temperature.modifier.FrigidnessTempModifier;
import com.momosoftworks.coldsweat.api.temperature.modifier.TempModifier;
import com.momosoftworks.coldsweat.api.temperature.modifier.WarmthTempModifier;
import com.momosoftworks.coldsweat.api.util.Temperature;
import com.momosoftworks.coldsweat.common.block.HearthBottomBlock;
import com.momosoftworks.coldsweat.util.world.WorldHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The ONLY reference in this codebase to Cold Sweat's own real ambient-world-
 * temperature calculation ({@link WorldHelper#getRoughTemperatureAt}) — kept
 * isolated in its own class, with no Cold-Sweat type in this class's own
 * public method signature, so that always-loaded classes (BrassHeaterBlockEntity,
 * RadiatorValveNorthBlockEntity) can safely call {@link #getWorldTemperatureC}
 * without ever forcing the JVM to resolve/link a Cold-Sweat-only type — the
 * same class-loading isolation this project already relies on for
 * {@link ColdSweatIntegration}/{@link ColdSweatHeatTemp} (see
 * {@link Mods#COLD_SWEAT}'s doc). Callers MUST check
 * {@link Mods#COLD_SWEAT} first; this class is only ever actually
 * loaded (by the JVM resolving the first real call into it) once that's true.
 * <p>
 * Replaces an earlier, wrong approach that approximated ambient °C straight
 * from the raw Minecraft biome temperature attribute — that's exactly what
 * this method deliberately avoids: {@code getRoughTemperatureAt} is Cold
 * Sweat's own real, cached-per-8-block-segment computation, which accounts
 * for biome, altitude, dimension, time of day, and nearby hearth/campfire
 * insulation — not just the biome's raw number.
 * <p>
 * <b>Bug fixed here:</b> this used to call the bare 2-arg
 * {@code getRoughTemperatureAt(level, pos)} overload, which defaults its
 * {@code flags} to 0 — Cold Sweat's real source shows that's the SLOW,
 * non-"sensitive" cache path ({@code interval = sensitive ? 200 : 1000}
 * ticks, i.e. up to 50 real seconds stale), even though this class's own doc
 * comment already (wrongly) claimed "~10s". Every reader of a position-based
 * query built on this — a PG Thermometer, PG's own {@code ThermalBehaviour}
 * ambient baseline — could sit on a reading up to 50 seconds out of date
 * after a real change (a Steam Hearth igniting, day turning to night),
 * which is exactly the kind of "doesn't always match" a live, per-tick
 * source like Cold Sweat's own HUD world-temp gauge (built from the
 * player's own continuously-ticking capability, not this cache at all)
 * would expose. Now passes {@code flags = 1} (the {@code sensitive} bit) for
 * the real 200-tick/10s window instead — the fastest real Cold Sweat ever
 * refreshes a position query, whether or not asked for it.
 */
public final class ColdSweatWorldTemp {
    /** Cold Sweat's own {@code sensitive} flag bit — see class doc. */
    private static final int SENSITIVE = 1;

    private ColdSweatWorldTemp() {
    }

    /** @return Cold Sweat's own real ambient world temperature at {@code pos}, in °C. */
    public static double getWorldTemperatureC(Level level, BlockPos pos) {
        double mcUnits = WorldHelper.getRoughTemperatureAt(level, pos, SENSITIVE);
        return Temperature.convert(mcUnits, Temperature.Units.MC, Temperature.Units.C, true);
    }

    /**
     * The UNCACHED counterpart to {@link #getWorldTemperatureC} — wraps
     * {@code WorldHelper.getTemperatureAt}, which real Cold Sweat itself uses
     * for its own exact-position consumers (the real Thermometer ITEM,
     * Thermolith, Waterskin — see that method's own real source) instead of
     * {@code getRoughTemperatureAt}'s per-8-block-segment cache (up to a real
     * 50-second staleness window even on its "sensitive" setting — see this
     * class's own doc). {@code AirconClimateAmbientTempMixin} patches BOTH
     * real methods identically, so this still carries every nearby
     * radiator/venter/Hearth's own additive delta — the only difference from
     * {@link #getWorldTemperatureC} is that the BASELINE portion (biome,
     * weather, altitude) is never stale here, which is exactly what
     * {@code ThermalBehaviourMixin} switched to (2026-09-20) after a real
     * report that Power Grid's own Thermometer read as "dissociated" from
     * live flood-fill changes — Cold Sweat's own segment cache was the most
     * likely remaining explanation once every other hop in the chain checked
     * out correct by direct code inspection. Costs a real (if fairly cheap)
     * {@code Temperature.apply} call every invocation with no memoization of
     * its own — acceptable for how infrequently this is actually called (see
     * {@code ThermalBehaviourMixin}'s own throttling), not something to call
     * from a genuinely hot per-tick-per-entity path.
     */
    public static double getExactWorldTemperatureC(Level level, BlockPos pos) {
        double mcUnits = WorldHelper.getTemperatureAt(level, pos);
        return Temperature.convert(mcUnits, Temperature.Units.MC, Temperature.Units.C, true);
    }

    /**
     * The inverse of {@link #getWorldTemperatureC} — converts a plain °C
     * value into Cold Sweat's own internal "MC" temperature unit, e.g. for
     * {@code AirconVenterBlockEntity}/{@code RadiatorValveNorthBlockEntity}
     * to compute the additive delta {@code AirconClimateAmbientTempMixin}
     * sums into {@code getRoughTemperatureAt}'s real return value. Kept in
     * this same isolated class (not called from the mixin's own
     * always-loaded package directly) for the identical class-loading reason
     * documented above — {@link com.momosoftworks.coldsweat.api.util.Temperature}
     * must never be referenced from a class that loads regardless of whether
     * Cold Sweat is installed.
     * <p>
     * Safe to call on a plain DELTA (not just an absolute temperature),
     * despite the name: confirmed by reading Cold Sweat's real
     * {@code Temperature.convert} source — the C↔MC conversion is a pure
     * linear scale ({@code MC = C / 25}) with no additive offset at all
     * (unlike F, which adds/subtracts 32°); the {@code absolute} parameter
     * this passes {@code true} for only ever matters for that F offset, so
     * converting a delta and converting an absolute value produce identically
     * scaled results here.
     */
    public static double celsiusToMc(double celsiusC) {
        return Temperature.convert(celsiusC, Temperature.Units.C, Temperature.Units.MC, true);
    }

    /**
     * Cold Sweat's habitable world-temperature range as the player configured it ({@code ConfigSettings.MIN_TEMP} /
     * {@code MAX_TEMP}, kept in MC units; checked with javap against 2.4.3.1), in degrees C: {@code {min, max}}.
     * The Aircon Motor's default thermostat setting is picked inside it.
     */
    public static double[] habitableRangeC() {
        double min = com.momosoftworks.coldsweat.config.ConfigSettings.MIN_TEMP.get();
        double max = com.momosoftworks.coldsweat.config.ConfigSettings.MAX_TEMP.get();
        return new double[] {
                Temperature.convert(min, Temperature.Units.MC, Temperature.Units.C, true),
                Temperature.convert(max, Temperature.Units.MC, Temperature.Units.C, true)};
    }

    // --- the room model's split reading, the same shape as LsoWorldTemp: outside vs block heat ---

    /**
     * Cold Sweat's world temperature at {@code pos} WITHOUT block heat or Hearth insulation, C: its own WORLD
     * modifier chain (biome, time, altitude, weather, depth...) on its dummy player, minus every
     * {@code BlockTempModifier} (additive with a clamp; checked in 2.4.3.1). Uncached, so never the 8-block
     * segment cache's stale value. This is a room's {@code naturalC}: a radiator, furnace or Hearth in the room must
     * not raise the "outside" the room's devices and thermostat measure against (that was a feedback loop).
     */
    public static double outsideTemperatureC(Level level, BlockPos pos) {
        Player dummy = placedDummy(level, pos);
        return Temperature.convert(Temperature.apply(0, dummy, Temperature.Trait.WORLD, outsideChain(dummy), true),
                Temperature.Units.MC, Temperature.Units.C, true);
    }

    /**
     * What Cold Sweat's block heat (furnaces, campfires, lava, ice...) and its real Hearth's insulation add at
     * {@code pos}, C (negative near cold blocks). The expensive part (a block scan), so CIO samples it only when a
     * room's heat sources change or on the slow natural refresh. Never added to an entity's offset: Cold Sweat
     * already gives every entity its block heat by distance itself, as LSO does.
     */
    public static double blockInfluenceC(Level level, BlockPos pos) {
        Player dummy = placedDummy(level, pos);
        List<TempModifier> outside = outsideChain(dummy);
        List<TempModifier> full = new ArrayList<>(Temperature.getModifiers(dummy, Temperature.Trait.WORLD));
        WorldHelper.InsulationSnapshot insulation = WorldHelper.getInsulationAt(level, pos, 2);
        if (insulation.cooling() > 0) {
            full.add(new FrigidnessTempModifier(insulation.cooling()));
        }
        if (insulation.heating() > 0) {
            full.add(new WarmthTempModifier(insulation.heating()));
        }
        double withBlocks = Temperature.apply(0, dummy, Temperature.Trait.WORLD, full, true);
        double without = Temperature.apply(0, dummy, Temperature.Trait.WORLD, outside, true);
        return Temperature.convert(withBlocks - without, Temperature.Units.MC, Temperature.Units.C, true);
    }

    /** A test for "Cold Sweat has block heat for this block, or it is a Hearth", remembering each state. Good for one room scan. */
    public static Predicate<BlockState> newSourceProbe() {
        Map<BlockState, Boolean> known = new IdentityHashMap<>();
        return state -> known.computeIfAbsent(state,
                s -> s.getBlock() instanceof HearthBottomBlock || !BlockTempRegistry.getBlockTempsFor(s).isEmpty());
    }

    private static Player placedDummy(Level level, BlockPos pos) {
        Player dummy = WorldHelper.getDummyPlayer(level);
        dummy.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return dummy;
    }

    private static List<TempModifier> outsideChain(Player dummy) {
        List<TempModifier> outside = new ArrayList<>();
        for (TempModifier modifier : Temperature.getModifiers(dummy, Temperature.Trait.WORLD)) {
            if (!(modifier instanceof BlockTempModifier)) {
                outside.add(modifier);
            }
        }
        return outside;
    }
}
