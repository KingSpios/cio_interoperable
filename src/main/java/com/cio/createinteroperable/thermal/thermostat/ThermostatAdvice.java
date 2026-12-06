package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.cio.createinteroperable.thermal.aircon.DuctHeaterCore;
import com.cio.createinteroperable.thermal.aircon.HeatPump;
import com.cio.createinteroperable.thermal.climate.RoomDemand;


/**
 * The Thermostat's EFFICIENCY tab: can what serves this zone hold the target, how hard will it work, how long to get
 * there, and what to add if it falls short. Pure arithmetic on a {@link ThermostatMapPacket.Analysis} and the heat
 * pump model ({@link HeatPump}), so the advice and the units' real behaviour share one set of numbers:
 * <ul>
 *   <li><b>Need</b>: what holding the target takes, HU/t (the rooms' model hold plus what their controller learned).</li>
 *   <li><b>Deliverable</b>: the units' cooling (or heat pump + duct heater heat), each by this zone's share of it,
 *   capped by the venters (each moves at most {@link RoomDemand#VENTER_AIR_HU} HU/t), plus Steam Hearths for heat.</li>
 *   <li><b>Verdict</b>: need under {@link #EASY_BELOW} of deliverable is easy, up to all of it tight, beyond it short.</li>
 *   <li><b>Recommendation</b> (tight, short or nothing): enough to run at {@link #HEADROOM} of capacity: motors of the
 *   best tier in use at today's outside temperature, venters to carry the air, or Duct Heaters for heat.</li>
 * </ul>
 */
public final class ThermostatAdvice {
    /** Under this share of what can be delivered, holding the target is easy. */
    public static final double EASY_BELOW = 0.6;
    /** Recommendations size things so the units run at no more than this share of their power. */
    public static final double HEADROOM = 0.8;
    /** A need under this many HU/t is nothing: the zone holds itself. */
    public static final double IDLE_HU = 1.0;
    /** Within this of the target the room is there, C (TURBO's band). */
    public static final double THERE_C = AirconVenterBlockEntity.TURBO_BAND_C;

    public enum Verdict {
        /** Nothing to go on yet (no room, no outside reading). */
        NO_DATA,
        /** The zone holds the target by itself. */
        IDLE,
        /** Nothing serves the zone the way it needs. */
        NOTHING,
        EASY,
        TIGHT,
        SHORT
    }

    /**
     * @param needHU      HU/t to hold the target (positive; {@code cooling} says which way)
     * @param deliverHU   HU/t what serves the zone can give that way
     * @param percent     share of it holding the target takes (100 when short)
     * @param holdKW      the units' draw to hold the target (or all they can give, when short), kW
     * @param settleC     where it settles when short (NaN otherwise)
     * @param seconds     seconds to reach the target the way the zone runs now (TURBO or not), 0 when there, -1 when
     *                    it can't
     * @param secondsTurbo the same with TURBO on
     * @param addHU       extra capacity the recommendation adds up to, HU/t
     * @param addMotors   motors of {@code motorTier} that would give it (0 = none needed)
     * @param addHeaters  Duct Heaters that would give it instead (heating; 0 = none)
     * @param addVenters  venters to carry the air (0 = enough)
     * @param leakPercent share of the zone's load lost through holes and open doors
     * @param sealHU      HU/t sealing those would save
     */
    public record Advice(Verdict verdict, boolean cooling, double needHU, double deliverHU, int percent, double holdKW,
                         double settleC, int seconds, int secondsTurbo, double addHU, int addMotors, int motorTier, int addHeaters,
                         int addVenters, int leakPercent, double sealHU) {
        public boolean recommends() {
            return addMotors > 0 || addHeaters > 0 || addVenters > 0;
        }
    }

    private ThermostatAdvice() {
    }

    public static Advice advise(ThermostatMapPacket.Analysis a) {
        return advise(a, false);
    }

    /**
     * Ticks to bring the error from {@code e0} to within {@link #THERE_C}, C, the way the venters meter
     * ({@link RoomDemand#law}): they ask for the hold plus {@code gain x error x load}, capped at what is delivered,
     * the gain set by the room's size and TURBO ({@link RoomDemand#gain}). The room follows its heat with time
     * constant {@code tau}. {@code margin}: how far past the target full output would take the room, C
     * ((deliver - need) / load). While the push is over the cap the room runs at full output toward target + margin;
     * below it the error falls as e^(-(1 + gain) t / tau).
     */
    public static double etaTicks(double e0, double margin, double tau, boolean turbo) {
        if (e0 <= THERE_C) {
            return 0;
        }
        margin = Math.max(1e-6, margin);
        double gain = RoomDemand.gain(tau, turbo, RoomDemand.ACTUATOR_LAG_TICKS);
        double saturated = margin / gain; // below this error the push no longer reaches full output
        double ticks = 0, e = e0;
        if (e > saturated) {
            double to = Math.max(saturated, THERE_C);
            ticks += tau * Math.log((e + margin) / (to + margin));
            e = to;
        }
        if (e > THERE_C) {
            ticks += tau / (1 + gain) * Math.log(e / THERE_C);
        }
        return ticks;
    }

    /** As {@link #advise(ThermostatMapPacket.Analysis)}, timing it with TURBO on or off as the zone runs. */
    public static Advice advise(ThermostatMapPacket.Analysis a, boolean turbo) {
        if (a == null || !Float.isFinite(a.outsideC()) || !Float.isFinite(a.targetC()) || a.volume() <= 0) {
            return new Advice(Verdict.NO_DATA, false, 0, 0, 0, 0, Double.NaN, -1, -1, 0, 0, 0, 0, 0, 0, 0);
        }
        double signed = a.holdHU() + a.trimHU();
        boolean cooling = signed < 0;
        double need = Math.abs(signed);
        double load = Math.max(1e-3, cooling ? a.loadCool() : a.loadHeat());
        double leak = cooling ? a.leakCool() : a.leakHeat();
        int leakPercent = (int) Math.round(100 * Math.min(1.0, leak / load));
        double sealHU = need * Math.min(1.0, leak / load);

        int bestTier = 0;
        double units = 0;
        for (ThermostatMapPacket.Unit u : a.units()) {
            bestTier = Math.max(bestTier, u.tier());
            units += (cooling ? u.coolHU() : u.heatHU() + u.auxHU()) * u.share();
        }
        double venterCap = a.venters() * RoomDemand.VENTER_AIR_HU;
        double air = Math.min(units, venterCap);
        double hearths = cooling ? 0 : a.hearthHU();
        double deliver = air + hearths;
        if (need < IDLE_HU) {
            return new Advice(Verdict.IDLE, cooling, need, deliver, 0, 0, Double.NaN, 0, 0, 0, 0, bestTier, 0, 0, leakPercent, sealHU);
        }

        // What would let the units run at HEADROOM: more units (motors or duct heaters) and the venters to carry it.
        double wanted = need / HEADROOM;
        double unitsWanted = Math.max(0, wanted - hearths);
        double unitShort = Math.max(0, unitsWanted - units);
        double venterShort = Math.max(0, unitsWanted - venterCap);
        int motorTier = cooling ? bestTier : Math.max(1, bestTier); // heating needs a Reversing Valve
        double perMotor = cooling ? HeatPump.coolCapacityPerMotor(motorTier, a.outsideC())
                : HeatPump.heatCapacityPerMotor(motorTier, a.outsideC());
        int addMotors = unitShort > 0 ? (int) Math.ceil(unitShort / Math.max(1e-3, perMotor)) : 0;
        int addHeaters = !cooling && unitShort > 0 ? (int) Math.ceil(unitShort / DuctHeaterCore.RATED_HU) : 0;
        int addVenters = venterShort > 0 ? (int) Math.ceil(venterShort / RoomDemand.VENTER_AIR_HU) : 0;
        double addHU = Math.max(unitShort, venterShort);

        double cop = cooling ? HeatPump.copCooling(Math.max(0, bestTier), a.outsideC()) : HeatPump.copHeating(motorTier, a.outsideC());
        if (deliver <= 0.5) {
            return new Advice(Verdict.NOTHING, cooling, need, 0, 0, 0, Double.NaN, -1, -1, addHU, addMotors, motorTier, addHeaters,
                    addVenters, leakPercent, sealHU);
        }
        double ratio = need / deliver;
        double fromUnits = Math.max(0, Math.min(need, deliver) - hearths);
        double holdKW = Math.min(fromUnits, air) * HeatPump.wattsPerHU(cop) / 1000.0;
        int percent = (int) Math.round(100 * Math.min(1.0, ratio));
        double sign = cooling ? 1 : -1; // cooling: falling short leaves it warmer
        if (ratio > 1.0) {
            double settle = a.targetC() + sign * (need - deliver) / load;
            return new Advice(Verdict.SHORT, cooling, need, deliver, 100, holdKW, settle, -1, -1, addHU, addMotors, motorTier,
                    addHeaters, addVenters, leakPercent, sealHU);
        }
        // How long to get there, the way the venters meter (see etaTicks), and with TURBO.
        int seconds = 0, secondsTurbo = 0;
        double reading = Float.isFinite(a.readingC()) ? a.readingC() : a.targetC();
        double error = cooling ? reading - a.targetC() : a.targetC() - reading;
        if (error > THERE_C && a.tauTicks() > 0) {
            double margin = (deliver - need) / load;
            seconds = (int) Math.ceil(etaTicks(error, margin, a.tauTicks(), turbo) / 20.0);
            secondsTurbo = (int) Math.ceil(etaTicks(error, margin, a.tauTicks(), true) / 20.0);
        }
        Verdict verdict = ratio <= EASY_BELOW ? Verdict.EASY : Verdict.TIGHT;
        boolean advise = verdict == Verdict.TIGHT;
        return new Advice(verdict, cooling, need, deliver, percent, holdKW, Double.NaN, seconds, secondsTurbo, advise ? addHU : 0,
                advise ? addMotors : 0, motorTier, advise ? addHeaters : 0, advise ? addVenters : 0, leakPercent, sealHU);
    }
}
