package com.cio.createinteroperable.inverter.cee;

import java.util.Locale;
import java.util.Random;

/**
 * How the inverter shares its output with other sources: plain Java, one call per game tick, so
 * it runs the same in game and in the off-line solver test.
 *
 * <ul>
 *   <li>{@link Mode#LISTEN}: output open; it reads whatever is on its phase pins
 *   ({@link GridSense}). A clean grid for {@link #SYNC_TICKS} ticks that it can feed (frequency
 *   in range, DC input at least the grid's phase voltage) &rarr; {@link Mode#FOLLOW}. Quiet for a
 *   random 1-2 s &rarr; {@link Mode#FORM}. The random wait means two inverters switched on together
 *   don't both start their own grid: whichever starts first, the other hears it and follows.</li>
 *   <li>{@link Mode#FORM}: its own grid, as before 0.1.290 (a stiff voltage source). If another
 *   source fights it out of step (current limit with power flowing in) it stops and listens.</li>
 *   <li>{@link Mode#FOLLOW}: a grid-tied inverter. The bridge is current-controlled
 *   ({@link InverterCore}: deadbeat through its filter inductor, bounded by the DC bus) with the
 *   current in phase with the grid's voltage, so it only ever adds real power. How much: a P-V
 *   droop ({@link #DROOP}) towards a target phase voltage (the panel setpoint, else the grid's
 *   voltage when it joined): its full rated current 5 % below the target, nothing at it. To join
 *   at all the DC must reach {@code 2 sqrt 2} times the grid's phase volts (a bridge's phase peak
 *   is half its DC). Each tick it runs {@link #DRIFT} fast: a real grid pulls it back,
 *   but on its own (the grid gone, only its own current making the voltage) the frequency runs away
 *   and it notices within a second (anti-islanding, as real grid-tied inverters do).</li>
 *   <li>{@link Mode#HOLD_OFF}: after losing the grid, output open for 3 s, then listen again.</li>
 * </ul>
 *
 * <p>{@link Note} says why it is doing what it does, for the goggles, visor and computers.</p>
 */
public final class GridTie {
    enum Mode { LISTEN, FORM, FOLLOW, HOLD_OFF }

    /** Why the inverter is in its mode. The first three keep it from joining a grid. */
    public enum Note {
        NONE, DC_TOO_LOW, BAD_FREQUENCY, NOT_AC, LOST, FOREIGN, BACKFEED, HOLDING, STANDBY,
        /** The override is on: its own grid, whatever else is on the output. */
        OVERRIDE;

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean isFault() {
            return this == DC_TOO_LOW || this == BAD_FREQUENCY || this == NOT_AC;
        }
    }

    static final int SYNC_TICKS = 10;
    static final int LISTEN_MIN_TICKS = 20;
    static final int LISTEN_SPREAD_TICKS = 20;
    static final int NOT_AC_TICKS = 20;
    static final int LOST_TICKS = 3;
    static final int HOLD_OFF_TICKS = 60;
    static final int FOREIGN_TICKS = 20;
    /** Following runs this much faster than the grid it measured (anti-islanding drift). */
    static final double DRIFT = 0.005;
    /** Following stops when the grid's frequency moves this far from the one it is tracking. */
    static final double LOST_HZ_FRACTION = 0.05;
    /** How fast the tracked frequency follows a slowly changing grid, per tick. */
    private static final double TRACK = 0.02;
    /**
     * P-V droop band: following, it feeds its full rated current when the grid is this fraction
     * below the target, nothing at the target, in proportion between. Proportional, so it can't wind
     * up against a grid it can't move (a stiff grid below target gets a steady part of the rating).
     */
    static final double DROOP = 0.05;

    private final Random random;
    private Mode mode = Mode.LISTEN;
    private int ticks, quietTicks, steadyTicks, unsteadyTicks, lostTicks, foreignTicks;
    private int listenTicks;
    private int microTicks = 1;
    private boolean syncReversed;
    private double syncHz, syncRms, target;
    /** Following: the share of the rating being fed, 0-1. */
    private double share;
    private double followAngle, followStep;
    private Note note = Note.NONE;
    private double noteA, noteB;
    private GridSense.Reading reading = GridSense.Reading.NONE;

    GridTie(long seed) {
        random = new Random(seed);
        listenTicks = newListenWindow(LISTEN_MIN_TICKS);
    }

    private int newListenWindow(int min) {
        return min + random.nextInt(LISTEN_SPREAD_TICKS + 1);
    }

    private void enter(Mode next) {
        mode = next;
        ticks = quietTicks = steadyTicks = unsteadyTicks = lostTicks = foreignTicks = 0;
        if (next != Mode.FOLLOW) {
            share = 0;
        }
    }

    /** Switched off, tripped or without DC: back to listening, but keep showing what the pins see. */
    void idle(GridSense.Reading r) {
        reading = r;
        if (mode != Mode.LISTEN || ticks != 0) {
            enter(Mode.LISTEN);
            listenTicks = newListenWindow(LISTEN_MIN_TICKS);
        }
        note = Note.NONE;
    }

    /**
     * One tick while the inverter is on, with DC in its window and not tripped.
     *
     * @param r           what the pins read this tick (meaningless while forming: that's its own voltage)
     * @param minPhaseW   forming: the lowest phase's mean power out (negative = flowing in)
     * @param totalW      forming: the three phases' power out, signed
     */
    void update(GridSense.Reading r, int microTicks, double dcVolts, double setpoint, double maxPower, double capHz,
                boolean override, boolean formLimiting, double minPhaseW, double totalW) {
        ticks++;
        this.microTicks = microTicks;
        if (override) {
            // The override: straight to its own grid, and stay there whatever it meets.
            if (mode != Mode.FORM) {
                enter(Mode.FORM);
            }
            reading = GridSense.Reading.NONE;
            note = Note.OVERRIDE;
            return;
        }
        if (note == Note.OVERRIDE) {
            // Override just switched off: listen again, a grid may be there to follow.
            enter(Mode.LISTEN);
            listenTicks = newListenWindow(LISTEN_MIN_TICKS);
            note = Note.NONE;
            return;
        }
        switch (mode) {
            case LISTEN -> listen(r, dcVolts, capHz);
            case FORM -> form(formLimiting, minPhaseW, totalW, maxPower);
            case FOLLOW -> follow(r, dcVolts, setpoint);
            case HOLD_OFF -> {
                reading = r;
                noteA = Math.max(0, Math.ceil((HOLD_OFF_TICKS - ticks) / 20.0));
                if (ticks >= HOLD_OFF_TICKS) {
                    enter(Mode.LISTEN);
                    listenTicks = newListenWindow(LISTEN_MIN_TICKS);
                }
            }
        }
    }

    private void listen(GridSense.Reading r, double dcVolts, double capHz) {
        reading = r;
        if (!r.present()) {
            steadyTicks = unsteadyTicks = 0;
            if (note.isFault()) {
                note = Note.NONE;
            }
            if (++quietTicks >= listenTicks) {
                enter(Mode.FORM);
                note = Note.NONE;
            }
            return;
        }
        quietTicks = 0;
        if (!r.steady()) {
            steadyTicks = 0;
            if (++unsteadyTicks >= NOT_AC_TICKS) {
                note = Note.NOT_AC;
            }
            return;
        }
        unsteadyTicks = 0;
        if (++steadyTicks < SYNC_TICKS) {
            return;
        }
        if (r.hz() < InverterDevice.MIN_HZ || r.hz() > Math.min(InverterDevice.MAX_HZ, capHz)) {
            note = Note.BAD_FREQUENCY;
            noteA = r.hz();
            noteB = Math.min(InverterDevice.MAX_HZ, capHz);
            return;
        }
        if (r.rms() > InverterCore.maxPhaseRms(dcVolts)) {
            note = Note.DC_TOO_LOW;
            noteA = dcVolts;
            noteB = neededDc(r.rms());
            return;
        }
        syncHz = r.hz();
        syncRms = r.rms();
        syncReversed = r.reversed();
        followAngle = r.nextAngle();
        followStep = r.stepDeg();
        enter(Mode.FOLLOW);
        note = Note.STANDBY;
        noteA = target = syncRms;
    }

    private void form(boolean limiting, double minPhaseW, double totalW, double maxPower) {
        reading = GridSense.Reading.NONE;
        if (limiting && minPhaseW < -0.01 * maxPower) {
            foreignTicks++;
        } else if (foreignTicks > 0) {
            foreignTicks--;
        }
        if (foreignTicks >= FOREIGN_TICKS) {
            enter(Mode.LISTEN);
            listenTicks = newListenWindow(2 * LISTEN_MIN_TICKS);
            note = Note.FOREIGN;
            return;
        }
        if (totalW < -0.02 * maxPower) {
            note = Note.BACKFEED;
            noteA = -totalW;
        } else if (note == Note.BACKFEED || note == Note.FOREIGN) {
            note = Note.NONE;
        }
    }

    private void follow(GridSense.Reading r, double dcVolts, double setpoint) {
        reading = r;
        boolean good = r.present() && r.steady() && r.rms() >= 0.3 * syncRms && r.reversed() == syncReversed
                && Math.abs(r.hz() - syncHz) <= LOST_HZ_FRACTION * syncHz;
        if (!good) {
            // Coast on the last good angle for a moment: one odd tick isn't a lost grid.
            followAngle = (followAngle + followStep * (1 + DRIFT) * microTicks) % 360.0;
            share *= 0.5;
            if (++lostTicks >= LOST_TICKS) {
                enter(Mode.HOLD_OFF);
                note = Note.LOST;
                noteA = HOLD_OFF_TICKS / 20.0;
            }
            return;
        }
        lostTicks = 0;
        syncHz += TRACK * (r.hz() - syncHz);
        followAngle = r.nextAngle();
        followStep = r.stepDeg();
        if (r.rms() > InverterCore.maxPhaseRms(dcVolts)) {
            enter(Mode.LISTEN);
            listenTicks = newListenWindow(LISTEN_MIN_TICKS);
            note = Note.DC_TOO_LOW;
            noteA = dcVolts;
            noteB = neededDc(r.rms());
            return;
        }
        target = Math.min(setpoint > 0 ? setpoint : syncRms, InverterCore.maxPhaseRms(dcVolts));
        double error = (target - r.rms()) / Math.max(GridSense.MIN_GRID_VOLTS, target);
        share = Math.max(0, Math.min(1, error / DROOP));
        noteA = target;
        note = share >= 0.98 && error > 0.02 ? Note.HOLDING : share < 0.01 ? Note.STANDBY : Note.NONE;
    }

    Mode mode() {
        return mode;
    }

    Note note() {
        return note;
    }

    double noteA() {
        return noteA;
    }

    double noteB() {
        return noteB;
    }

    GridSense.Reading reading() {
        return reading;
    }

    /** Following: the phase voltage it supports the grid towards. */
    double target() {
        return target;
    }

    boolean followReversed() {
        return syncReversed;
    }

    /** Following: L1's current angle at the next tick's first micro-tick, and its step per micro-tick (with drift). */
    double followAngle() {
        return followAngle;
    }

    double followStep() {
        return followStep * (1 + DRIFT);
    }

    /** The grid's own step per micro-tick as measured (no drift): for predicting its voltage. */
    double gridStep() {
        return followStep;
    }

    /** Following: the current reference's peak per phase, the droop's share of the rated amps. */
    double followPeakAmps(double ratedAmps) {
        return Math.sqrt(2) * share * ratedAmps;
    }

    /** The DC a bridge needs to drive a grid of {@code phaseRms}: its phase peak is at most half the DC. */
    static double neededDc(double phaseRms) {
        return 2 * Math.sqrt(2) * phaseRms;
    }
}
