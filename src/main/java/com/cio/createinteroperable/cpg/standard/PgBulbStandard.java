package com.cio.createinteroperable.cpg.standard;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.grid.GridStandard;
import com.cio.createinteroperable.mixin.powergrid.LightBulbAccessor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.patryk3211.powergrid.electricity.light.bulb.LightBulb;

/**
 * Re-rates every Power Grid bulb item (PG's LV Light Bulb, Light Bulb and Growth Lamp,
 * CIO's UV / IR Bulbs, any add-on's {@link LightBulb}) for the configured
 * {@link GridStandard}, once, at common setup.
 *
 * <p>A PG bulb's filament resistance runs linearly between {@code R_min} (cold) and
 * {@code R_max} (at its rated temperature), and {@code R_max = V^2 / P}. Scaling both by
 * {@code (V'/V)^2} makes the bulb reach the same temperature, light and wattage at
 * {@code V'} that it did at {@code V}, so fixtures, light levels and burn-out all follow.
 * The rated {@code voltage} field (the tooltip) is moved too. Bulbs rated 0 V (resistance-only
 * tooltips) are left alone.</p>
 */
public final class PgBulbStandard {

    private PgBulbStandard() {
    }

    public static void apply() {
        if (GridStandard.current() == GridStandard.OFF) {
            return;
        }
        int changed = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof LightBulb) || !((Object) item instanceof LightBulbAccessor bulb)) {
                continue;
            }
            float shipped = bulb.createinteroperable$getVoltage();
            float target = GridStandard.pgBulbVolts(shipped);
            if (item instanceof com.cio.createinteroperable.cpg.spectral.SpectralBulb) {
                // UV / IR Bulbs stay at least 240 V, even on the 12/120 standard.
                target = Math.max(target, GridStandard.SPECTRAL_FLOOR_VOLTS);
            }
            if (shipped <= 0f || target == shipped) {
                continue;
            }
            float k = (target / shipped) * (target / shipped);
            bulb.createinteroperable$setRMax(bulb.createinteroperable$getRMax() * k);
            bulb.createinteroperable$setRMin(bulb.createinteroperable$getRMin() * k);
            bulb.createinteroperable$setVoltage(target);
            changed++;
        }
        CreateInteroperable.LOGGER.info("Grid standard {}: re-rated {} Power Grid bulb(s)", GridStandard.current(), changed);
    }
}
