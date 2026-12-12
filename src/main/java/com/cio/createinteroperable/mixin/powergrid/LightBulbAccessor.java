package com.cio.createinteroperable.mixin.powergrid;

import org.patryk3211.powergrid.electricity.light.bulb.LightBulb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Power Grid's bulb ratings (set once from {@code LightBulb.setProperties} when the
 * item registers), opened so {@link com.cio.createinteroperable.cpg.standard.PgBulbStandard}
 * can re-rate them for the configured grid standard. Field names verified by
 * {@code javap} on Power Grid 0.6.0.1.
 */
@Mixin(LightBulb.class)
public interface LightBulbAccessor {
    @Accessor("R_max")
    float createinteroperable$getRMax();

    @Accessor("R_max")
    void createinteroperable$setRMax(float value);

    @Accessor("R_min")
    float createinteroperable$getRMin();

    @Accessor("R_min")
    void createinteroperable$setRMin(float value);

    @Accessor("voltage")
    float createinteroperable$getVoltage();

    @Accessor("voltage")
    void createinteroperable$setVoltage(float value);
}
