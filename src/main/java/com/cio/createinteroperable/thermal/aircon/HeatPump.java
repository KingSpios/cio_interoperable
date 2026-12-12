package com.cio.createinteroperable.thermal.aircon;

import net.minecraft.util.Mth;

/**
 * The HVAC unit's refrigeration physics: no fixed limits, only how a real vapour-compression heat pump behaves as the
 * outdoor temperature moves. Pure numbers (no Minecraft state), pinned by {@code HeatPumpTest}.
 *
 * <h3>Efficiency (COP)</h3>
 * The best possible ratio of heat moved to electricity used is Carnot's, set by how many degrees the heat is lifted:
 * {@code COP = eta * T_hot / (T_hot - T_cold)} heating, {@code eta * T_cold / (T_hot - T_cold)} cooling, temperatures in
 * kelvin. Heating, the indoor coil runs at {@link #CONDENSER_HEATING_C} and the outdoor coil {@link #EVAPORATOR_APPROACH_C}
 * below the outdoor air; cooling, the indoor coil runs at {@link #EVAPORATOR_COOLING_C} and the outdoor coil
 * {@link #CONDENSER_APPROACH_C} above the outdoor air. {@code eta} is how close the hardware gets to the ideal (real
 * units: 0.35-0.55), better by tier.
 *
 * <h3>Capacity</h3>
 * The compressor pumps a fixed volume of refrigerant per stroke; colder vapour is thinner, so heating output falls
 * smoothly (exponentially, by the tier's slope per degree) below its rating point ({@link #HEAT_RATING_C}); higher
 * tiers (vapour injection, better valves) fall off more gently. Cooling output falls slowly above its rating point
 * ({@link #COOL_RATING_C}). Neither ever stops at a set temperature. Above the rating point the compressor is at its
 * top speed, so output never exceeds {@link #RATED_HU_PER_MOTOR}; and a motor never draws more than its nameplate
 * {@link #NAMEPLATE_WATTS}: in extreme heat cooling slows to stay under it.
 *
 * <h3>Price</h3>
 * {@link #RESISTIVE_WATTS_PER_HU} watts make 1 HU/t of heat in a plain resistive element (COP 1, the Duct Heater); the
 * heat pump draws that divided by its COP.
 */
public final class HeatPump {
    /** Watts per HU/t of a resistive element: COP 1. */
    public static final double RESISTIVE_WATTS_PER_HU = 100.0;
    /** One motor's output at its rating point, HU/t (heating at 7 C outside, cooling at 35 C outside). */
    public static final float RATED_HU_PER_MOTOR = 160f;
    /** The most one motor ever draws, W. */
    public static final int NAMEPLATE_WATTS = 6000;

    public static final double CONDENSER_HEATING_C = 45.0, EVAPORATOR_APPROACH_C = 8.0;
    public static final double EVAPORATOR_COOLING_C = 5.0, CONDENSER_APPROACH_C = 15.0;
    public static final double HEAT_RATING_C = 7.0, COOL_RATING_C = 35.0;
    /** Cooling output lost per degree above {@link #COOL_RATING_C}, and the least it falls to. */
    private static final double COOL_SLOPE = 0.01, COOL_MIN_FACTOR = 0.3;
    /** Real compressors top out around here even when the lift is tiny. */
    public static final double MAX_COP = 8.0;
    private static final double MIN_COP = 0.5;
    private static final double KELVIN = 273.15;

    /** Second-law efficiency by tier (0 = a cooling-only Air Conditioner, then Basic, Domestic, Premium, Commercial). */
    private static final double[] ETA = {0.35, 0.35, 0.40, 0.45, 0.50};
    /** Heating capacity lost per degree below {@link #HEAT_RATING_C}, by tier (exponential). */
    private static final double[] HEAT_SLOPE = {0.030, 0.030, 0.026, 0.022, 0.018};

    private HeatPump() {
    }

    private static int tierIndex(int tier) {
        return Mth.clamp(tier, 0, ETA.length - 1);
    }

    public static double eta(int tier) {
        return ETA[tierIndex(tier)];
    }

    /** Heating capacity lost per degree C below the rating point, as a fraction (0.03 = 3 %). */
    public static double heatSlope(int tier) {
        return HEAT_SLOPE[tierIndex(tier)];
    }

    private static double cop(double eta, double numeratorK, double liftK) {
        if (liftK <= 0.5) {
            return MAX_COP;
        }
        return Mth.clamp(eta * numeratorK / liftK, MIN_COP, MAX_COP);
    }

    /** Heating COP with {@code outsideC} outdoor air. */
    public static double copHeating(int tier, double outsideC) {
        double hot = CONDENSER_HEATING_C + KELVIN;
        double cold = outsideC - EVAPORATOR_APPROACH_C + KELVIN;
        return Math.max(1.0, cop(eta(tier), hot, hot - cold));
    }

    /** Cooling COP with {@code outsideC} outdoor air. */
    public static double copCooling(int tier, double outsideC) {
        double cold = EVAPORATOR_COOLING_C + KELVIN;
        double hot = outsideC + CONDENSER_APPROACH_C + KELVIN;
        return cop(eta(tier), cold, hot - cold);
    }

    /** Watts per HU/t at {@code cop}. */
    public static double wattsPerHU(double cop) {
        return RESISTIVE_WATTS_PER_HU / Math.max(MIN_COP, cop);
    }

    /** One motor's heating output, HU/t, with {@code outsideC} outdoor air (compressor speed and nameplate both). */
    public static double heatCapacityPerMotor(int tier, double outsideC) {
        double thin = RATED_HU_PER_MOTOR * Math.min(1.0, Math.exp(heatSlope(tier) * (outsideC - HEAT_RATING_C)));
        return Math.min(thin, NAMEPLATE_WATTS / wattsPerHU(copHeating(tier, outsideC)));
    }

    /** One motor's cooling output, HU/t, with {@code outsideC} outdoor air. */
    public static double coolCapacityPerMotor(int tier, double outsideC) {
        double factor = Mth.clamp(1.0 - COOL_SLOPE * (outsideC - COOL_RATING_C), COOL_MIN_FACTOR, 1.0);
        return Math.min(RATED_HU_PER_MOTOR * factor, NAMEPLATE_WATTS / wattsPerHU(copCooling(tier, outsideC)));
    }

    // --- defrost ---

    /** Ticks a defrost cycle lasts: the outdoor coil is warmed and the unit gives no heat meanwhile. */
    public static final int DEFROST_TICKS = 600;
    /** Frost built per tick at full output, the worst temperature and saturated air: one cycle every 4000 ticks. */
    private static final double FROST_PER_TICK = 1.0 / 4000;

    /**
     * Frost the outdoor coil gathers per tick while heating at {@code load} (0..1) with {@code outsideC} air of
     * relative wetness {@code humidity} (the biome's downfall, 0..1). None above 6 C (the coil stays above freezing);
     * worst around -2 C; very cold air is dry, so it eases off again below, never below a quarter.
     */
    public static double frostPerTick(double outsideC, double humidity, double load) {
        double shape;
        if (outsideC > 6.0) {
            return 0.0;
        } else if (outsideC >= -2.0) {
            shape = (6.0 - outsideC) / 8.0;
        } else {
            shape = Math.max(0.25, 1.0 - (-2.0 - outsideC) / 24.0);
        }
        return FROST_PER_TICK * shape * Mth.clamp(humidity, 0.1, 1.0) * Mth.clamp(load, 0.0, 1.0);
    }
}
