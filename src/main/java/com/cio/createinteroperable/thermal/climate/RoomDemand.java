package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.thermal.aircon.AirconVenterBlockEntity;
import com.cio.createinteroperable.thermal.steam.SteamHearth;



/**
 * What one room needs to sit at a setting, and who gives it. Shared by the Thermostat (per room, from its sensors),
 * the venters (on their own, from the room's mean, when an HVAC unit in AUTO sets them) and the HVAC unit (to pick
 * its season).
 * <p>
 * The need is exact, not a guess: the room model says what holding the setting costs ({@code (set - baseline) x
 * load per degree}, less the heat of every device nobody regulates), plus a proportional push on the gap. It is then
 * handed out in order:
 * <ol>
 * <li><b>Outside air</b> first, when the outside is on the helpful side of the room (warmer for a room that wants
 * heat, colder for one that wants cooling): the venters let in just that much. No fluid; a discount on the
 * conditioned air, worth {@link #OUTSIDE_HU_PER_C} per degree between outside and the room, per venter.</li>
 * <li><b>Steam Hearths</b> next, for heat, when a thermostat runs them.</li>
 * <li><b>Conditioned air</b> for the rest, split over the room's open venters. A room that needs the other kind
 * of air than the unit makes gets none: it is left to the outside air and its own drift (passive), and the unit
 * never turns round for it.</li>
 * </ol>
 */
public final class RoomDemand {
    /** The least push per degree off the setting, in units of the room's own load per degree (see {@link #gain}). */
    public static final double PUSH_GAIN = 2.0;
    /**
     * How fast the room is brought onto the setting, ticks: the closed loop's time constant. Normal: a minute, gentle
     * on power. TURBO: 15 s, as fast as the devices can follow without carrying the room past the setting.
     */
    public static final double NORMAL_TAU_TICKS = 1200, TURBO_TAU_TICKS = 300;
    /**
     * How long the air takes to follow a new call, ticks: the venter's damper (10), its flow (12), the unit's compressor
     * ramp (20) and the controller's own 1 s beat. The loop is never asked to be faster than three times this, or the
     * air still on its way would carry the room past the setting.
     */
    public static final double ACTUATOR_LAG_TICKS = 60;

    /** Outside air one venter lets in: HU/t per degree between outside and the room. */
    public static final double OUTSIDE_HU_PER_C = 2.5;
    /** The most HU/t of air (outside or conditioned) one venter moves. */
    public static final double VENTER_AIR_HU = AirconVenterBlockEntity.DEMAND_PER_TICK;

    /**
     * @param holdHU     HU/t to hold the setting, signed (+ heat); no push
     * @param needHU     HU/t wanted now, signed: hold plus the push on the gap
     * @param outsideHU  of it, from outside air (all venters together), signed
     * @param hearthHU   of it, from thermostat-run Steam Hearths (heat only)
     * @param airHU      of it, from conditioned air (all venters together), signed
     * @param venters    the room's open venters sharing the air
     * @param hearthCapacity the regulated hearths' HU/t wide open
     * @param loadPerC   the room's HU/t per degree
     */
    public record Plan(double holdHU, double needHU, double outsideHU, double hearthHU, double airHU, int venters,
                       double hearthCapacity, double loadPerC) {
        public static final Plan NONE = new Plan(0, 0, 0, 0, 0, 0, 0, 0);

        public double outsidePerVenter() {
            return venters > 0 ? outsideHU / venters : 0.0;
        }

        public double airPerVenter() {
            return venters > 0 ? airHU / venters : 0.0;
        }

        /** The share of the regulated hearths' capacity to open. */
        public float hearthThrottle() {
            return hearthCapacity > 0 ? (float) Math.max(0.0, Math.min(1.0, hearthHU / hearthCapacity)) : 0f;
        }
    }

    private RoomDemand() {
    }

    /** The correction is worked on at most this often, ticks, however many callers ask (a thermostat, each venter). */
    static final int TRIM_STEP_TICKS = 20;
    /** Left unattended this long (nobody runs the room), the correction starts again from nothing, ticks. */
    static final int TRIM_FORGET_TICKS = 1200;
    /** The correction's integral time, in units of the room's own time constant; never shorter than {@link #TRIM_MIN_TICKS}. */
    static final double TRIM_TIME_FACTOR = 2.0;
    static final double TRIM_MIN_TICKS = 200;

    /**
     * The room's need without learning anything (computers, the unit's choice of season).
     *
     * @see #plan(ClimateRoom, double, double, boolean, long)
     */
    public static Plan plan(ClimateRoom room, double setpointC, double readingC, boolean hearthsRegulated) {
        return plan(room, setpointC, readingC, hearthsRegulated, Long.MIN_VALUE);
    }

    /**
     * One step of the room controller's correction ({@link ClimateRoom#trimHU}): what the room needs beyond the model.
     * An integral term: it grows by {@code PUSH_GAIN x load x error / Ti} per tick, Ti matched to the room's own time
     * constant, so a steady loss the model can't see (air that never arrives, a draught it misses) is met with
     * steady extra output and the room settles on the setting instead of short of it. It doesn't grow further while the
     * plan already asks more than the devices can give that way (no wind-up), and stays within {@code ±reach}.
     *
     * @param trim  the correction now, HU/t
     * @param error setting minus reading, C
     * @param load  the room's HU/t per degree
     * @param ti    integral time, ticks
     * @param dt    ticks since the last step
     * @param rest  the rest of the plan (hold plus the proportional push), HU/t
     * @param reach the most the room's regulated devices can give either way, HU/t
     */
    static double nextTrim(double trim, double error, double load, double ti, double dt, double rest, double reach) {
        return nextTrim(trim, error, load, ti, dt, rest, reach, PUSH_GAIN);
    }

    /** {@link #nextTrim(double, double, double, double, double, double, double)} at the loop's own {@code gain}. */
    static double nextTrim(double trim, double error, double load, double ti, double dt, double rest, double reach, double gain) {
        double next = trim + gain * load * error / ti * dt;
        double asked = rest + next;
        if (Math.abs(asked) > reach && Math.signum(asked) == Math.signum(error)) {
            next = trim; // already asking for everything this way: learning more would only wind up
        }
        return Math.max(-reach, Math.min(reach, next));
    }

    /**
     * The push per degree off the setting, in units of the room's load, for a room of time constant {@code tau}: the
     * closed loop then closes the gap with time constant {@code tau / (1 + gain)}, which is {@link #NORMAL_TAU_TICKS}
     * or {@link #TURBO_TAU_TICKS}, never faster than three times the air's lag ({@code lagTicks}), never a gain below
     * {@link #PUSH_GAIN}. A big room (slow on its own) gets a big gain, a small one a small gain: same approach either way.
     */
    public static double gain(double tau, boolean turbo, double lagTicks) {
        double lag = Math.max(ACTUATOR_LAG_TICKS, lagTicks);
        double want = Math.max(turbo ? TURBO_TAU_TICKS : NORMAL_TAU_TICKS, 3 * lag);
        // A room that reacts faster than its air can change (a closet) gets no push at all: it drifts onto the hold.
        double floor = Math.min(1.0, Math.max(0.0, tau / (3 * lag) - 1));
        return Math.max(floor, tau / want - 1);
    }

    /** The heading must stay within this from one step to the next for the room to count as steady, C. */
    static final double STEADY_C = 0.05;
    /** A steady heading this close to the setting needs nothing learned, C. */
    static final double LEARN_DEADBAND_C = 0.02;

    /**
     * The control law, pure. The room's mean follows its heat with time constant {@code tau}; its sensors read the
     * offset from the baseline stretched by stratification ({@code f}, 0.85 .. 1.15 by their height). So holding the
     * sensors on the setting takes {@code (set - baseline) / f x load - other}, and the push on the gap is
     * {@code gain x (set - reading) / f x load}: the sensors then close in on the setting at {@code tau / (1 + gain)},
     * landing on it, not past it ({@link #gain} keeps that slower than the air's lag).
     * <p>
     * The learned correction ({@code trim}) pays for what the model can't see (air that never arrives, a unit short of
     * voltage). It learns only from a real steady miss: the heading (where the room's present heat is taking the
     * sensors) has stopped moving and still falls short of the setting on the same side as the reading. While the room
     * is on its way, ramping up, or heading onto the setting, it learns nothing, so it never winds up and carries the
     * room past. Never while the devices are already maxed that way.
     *
     * @param base    the room's baseline (what it reads with none of its devices), C
     * @param f       the sensors' stratification factor ({@link com.cio.createinteroperable.thermal.climate.ClimateRoom#sensorFactor})
     * @param other   heat no device in the plan regulates, HU/t
     * @param heading where the room's mean is heading with its present heat, C
     * @param prevHeadingS the sensors' heading at the last step, C (NaN: unknown)
     * @param reach   the most the room's regulated devices give either way, HU/t
     * @param learn   ticks since the correction last stepped (0 = don't learn now)
     * @return {hold, push, trim (new), need, the sensors' heading now}
     */
    static double[] law(double set, double reading, double base, double f, double load, double other, double tau,
                        double gain, double heading, double prevHeadingS, double trim, double reach, double learn) {
        f = Double.isFinite(f) ? Math.max(0.8, Math.min(1.25, f)) : 1.0;
        double hold = (set - base) / f * load - other;
        double error = set - reading;
        double push = gain * error / f * load;
        double headingS = base + f * (heading - base);
        if (learn > 0 && reach > 0 && Double.isFinite(headingS) && Double.isFinite(prevHeadingS)) {
            double gap = set - headingS;
            boolean steady = Math.abs(headingS - prevHeadingS) < STEADY_C;
            if (steady && Math.abs(gap) > LEARN_DEADBAND_C && Math.signum(gap) == Math.signum(error)) {
                double ti = Math.max(Math.max(TRIM_MIN_TICKS, 6 * ACTUATOR_LAG_TICKS), TRIM_TIME_FACTOR * tau / (1 + gain));
                trim = nextTrim(trim, error / f, load, ti, learn, hold + push, reach, Math.max(1.0, gain));
            }
        }
        return new double[]{hold, push, trim, hold + trim + push, headingS};
    }

    /**
     * @param readingC         the room's reading (its sensors' mean, or its own mean temperature)
     * @param hearthsRegulated a thermostat runs the room's Steam Hearths (else their heat is just "other heat")
     * @param now              game time, to work on the room's learned correction (whoever runs the room passes
     *                         it; {@code Long.MIN_VALUE} uses the correction as it is)
     */
    public static Plan plan(ClimateRoom room, double setpointC, double readingC, boolean hearthsRegulated, long now) {
        return plan(room, setpointC, readingC, 1.0, hearthsRegulated, now);
    }

    /**
     * @param sensorFactor the reading's stratification factor ({@link ClimateRoom#sensorFactor} at the sensors'
     *                     heights; 1 for the room's own mean)
     */
    public static Plan plan(ClimateRoom room, double setpointC, double readingC, double sensorFactor, boolean hearthsRegulated,
                            long now) {
        if (room == null || room.isRemoved() || Double.isNaN(room.naturalC()) || Double.isNaN(readingC)
                || Double.isNaN(setpointC)) {
            return Plan.NONE;
        }
        if (room.isOpen()) {
            // Open air can't be held anywhere: run nothing (and learn nothing) rather than blow flat out at the sky.
            return Plan.NONE;
        }
        double regulated = 0, hearthCapacity = 0, lag = ACTUATOR_LAG_TICKS;
        int venters = 0;
        boolean turbo = false;
        for (ClimateDevice device : room.devices()) {
            if (device.isRemoved()) {
                continue;
            }
            if (device instanceof AirconVenterBlockEntity venter) {
                regulated += room.reportedHU(device);
                if (venter.canMeter()) {
                    venters++;
                    turbo |= venter.turboOn();
                    if (setpointC > room.temperatureC()) {
                        lag = Math.max(lag, ACTUATOR_LAG_TICKS + venter.heatLagTicks()); // warm air from high up sinks slowly
                    }
                }
            } else if (hearthsRegulated && device instanceof SteamHearth hearth) {
                regulated += room.reportedHU(device);
                hearthCapacity += Math.max(0.0, hearth.maxHeatHU());
            }
        }
        // Heat nobody regulates: unregulated devices, and what open doors bring in from (or take out to) next door.
        double other = room.netHU() - regulated + room.linkHeatHU();
        double load = room.loadPerC(setpointC >= room.baselineC());
        double reach = venters * VENTER_AIR_HU + hearthCapacity;
        double tau = room.responseTicks();
        double gain = gain(tau, turbo, lag);
        double trim = room.trimHU();
        double learn = 0;
        if (now != Long.MIN_VALUE && reach > 0) {
            long last = room.trimTick();
            if (last == Long.MIN_VALUE || now - last > TRIM_FORGET_TICKS || now < last) {
                room.setTrim(0.0, now); // nobody ran the room for a while: start learning afresh
                trim = 0.0;
            } else if (now - last >= TRIM_STEP_TICKS) {
                learn = now - last;
            }
        }
        double[] law = law(setpointC, readingC, room.baselineC(), sensorFactor, load, other, tau, gain,
                room.targetTemperatureC(), room.lastHeadingC(), trim, reach, learn);
        double hold = law[0];
        if (learn > 0) {
            trim = law[2];
            room.setTrim(trim, now);
            room.setLastHeadingC(law[4]);
        }
        double need = law[3];

        double outside = 0;
        double outsideGap = room.naturalC() - room.temperatureC();
        if (venters > 0 && outsideGap * need > 0) {
            double cap = Math.min(VENTER_AIR_HU, Math.abs(outsideGap) * OUTSIDE_HU_PER_C) * venters;
            outside = Math.signum(need) * Math.min(Math.abs(need), cap);
        }
        double rest = need - outside;
        double hearth = rest > 0 ? Math.min(rest, hearthCapacity) : 0;
        rest -= hearth;
        double air = venters > 0 ? Math.max(-VENTER_AIR_HU * venters, Math.min(VENTER_AIR_HU * venters, rest)) : 0;
        return new Plan(hold, need, outside, hearth, air, venters, hearthCapacity, load);
    }
}
