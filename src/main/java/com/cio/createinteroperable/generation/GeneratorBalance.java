package com.cio.createinteroperable.generation;

import com.cio.createinteroperable.CIOConfig;

/**
 * Generator Balance: Power Grid (CPG) and Electro Energetics (CEE) charge a different number of stress units (SU)
 * for the same electrical power, so a CEE alternator turns the same shaft into about six times the watts.
 * Read from the decompiled jars (PG 8648636, CEE 8345582):
 * <ul>
 *   <li>CEE: shaft stress per rpm is {@code (magnets + 0.125) x rotorPowerMultiplier x rotorStressMultiplier}, output is
 *       {@code magnets x rpm x rotorPowerMultiplier} W, so about {@code 1 / rotorStressMultiplier} W per SU (1 by default).</li>
 *   <li>PG: the generator clutch drives the rotor with {@code torqueForStress x stress x pi / 30}; the winding's EMF is
 *       {@code field x omega} and its back-torque {@code field x current}, so at full load
 *       {@code W = torque x omega = stress x rpm x torqueForStress x pi^2 / 900}: {@value #PG_W_PER_SU_PER_TORQUE} W per SU
 *       per unit of {@code torqueForStress} (15 by default, so 0.1645 W per SU).</li>
 * </ul>
 * The mode only changes what CIO's two mixins read at the point of generation; nothing is written to either mod's
 * config files, so UNBALANCED is always a clean undo. <b>Restart-only</b> (user decision 2026-11-21): the mode is read
 * once when a world or server starts ({@link #activate}) and stays fixed for that session, so every alternator and
 * clutch sees one value from load on and the shaft networks' cached stress never goes stale. A change made in game is
 * saved for the next start. Pure math, no PG / CEE types.
 */
public final class GeneratorBalance {
    /** Watts per SU, per unit of PG's {@code torqueForStress}: pi^2 / 900. */
    public static final double PG_W_PER_SU_PER_TORQUE = Math.PI * Math.PI / 900.0;

    public enum Mode {
        /** Neither mod is touched: PG ~0.16 W per SU, CEE ~1 W per SU. */
        UNBALANCED("unbalanced"),
        /** "Auto Match: CEE": PG generators are made to give what CEE gives (PG's stress-to-torque is raised). */
        MATCH_CEE("match_cee"),
        /** "Auto Match: CPG": CEE alternators are made to give what PG gives (CEE's SU per watt is raised). */
        MATCH_CPG("match_cpg");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        /** Lang key (under {@code createinteroperable.}) of the button / value label. */
        public String labelKey() {
            return "generation.mode." + id;
        }
    }

    /**
     * The two mods' own config values, read live for the manual's "right now" notes. Implemented by a class that may touch
     * both mods ({@code generation.interop}) and handed over by {@code BridgeModule}, so the neutral screen never names
     * them. A value is NaN while its config is not loaded (no world open).
     */
    public interface RateSource {
        /** CEE's {@code rotorStressMultiplier} (SU per watt; default {@value #CEE_STRESS_DEFAULT}). */
        double ceeStressMultiplier();

        /** PG's {@code kinetics.torqueForStress} (default {@value #PG_TORQUE_DEFAULT}). */
        double pgTorqueForStress();

        double CEE_STRESS_DEFAULT = 1.0;
        double PG_TORQUE_DEFAULT = 15.0;
    }

    private static volatile RateSource rateSource;

    /** Null unless both mods are installed. */
    public static RateSource rateSource() {
        return rateSource;
    }

    public static void setRateSource(RateSource source) {
        rateSource = source;
    }

    /** Where a server runs: the mode it started with, fixed for the session ({@link #activate}). */
    private static volatile Mode active = Mode.UNBALANCED;
    /** On a client: the server's mode in force, and what it will be after the next restart, as the server said. */
    private static volatile Mode synced = Mode.UNBALANCED;
    private static volatile Mode syncedPending = Mode.UNBALANCED;

    private GeneratorBalance() {
    }

    /** Server start (dedicated, or a single-player / LAN world opening): fix the mode for this session. */
    public static void activate() {
        active = configured();
        synced = syncedPending = active;
    }

    /**
     * The setting in force, read at the point of generation. Wherever a server runs that is the mode it started with;
     * a client of someone else's server has only what that server told it ({@link #synced}), never its own file.
     */
    public static Mode mode() {
        return net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() == null ? synced : active;
    }

    /** Server side: the mode in force this session. */
    static Mode active() {
        return active;
    }

    /** This game's own config value: what the next start will use (the server's, on a server). */
    static Mode configured() {
        return CIOConfig.SPEC.isLoaded() ? CIOConfig.GENERATOR_BALANCE.get() : Mode.UNBALANCED;
    }

    /** Client: the mode in force on the server. */
    public static Mode synced() {
        return synced;
    }

    /** Client: the mode the server will use after its next restart (equal to {@link #synced} when nothing is pending). */
    public static Mode syncedPending() {
        return syncedPending;
    }

    static void setSynced(Mode inForce, Mode pending) {
        synced = inForce;
        syncedPending = pending;
    }

    /**
     * PG's {@code torqueForStress} to use for a generator's drive force: under MATCH_CEE the value that gives PG the
     * same W per SU CEE has with its own current stress multiplier ({@code 1 / ceeStressMultiplier}).
     */
    public static float pgTorqueForStress(float configured, float ceeStressMultiplier) {
        return pgTorqueForStress(mode(), configured, ceeStressMultiplier);
    }

    public static float pgTorqueForStress(Mode mode, float configured, float ceeStressMultiplier) {
        if (mode != Mode.MATCH_CEE || !(ceeStressMultiplier > 0)) {
            return configured;
        }
        return (float) (1.0 / (ceeStressMultiplier * PG_W_PER_SU_PER_TORQUE));
    }

    /**
     * CEE's {@code rotorStressMultiplier} to use for an alternator's stress: under MATCH_CPG the value that gives CEE the
     * same W per SU PG has with its own current {@code torqueForStress}.
     */
    public static float ceeStressMultiplier(float configured, float pgTorqueForStress) {
        return ceeStressMultiplier(mode(), configured, pgTorqueForStress);
    }

    public static float ceeStressMultiplier(Mode mode, float configured, float pgTorqueForStress) {
        if (mode != Mode.MATCH_CPG || !(pgTorqueForStress > 0)) {
            return configured;
        }
        return (float) (1.0 / (pgTorqueForStress * PG_W_PER_SU_PER_TORQUE));
    }

    /** Ideal W per SU of a PG generator at this {@code torqueForStress}. */
    public static double pgWattsPerSu(double torqueForStress) {
        return torqueForStress * PG_W_PER_SU_PER_TORQUE;
    }

    /** Ideal W per SU of a CEE alternator at this {@code rotorStressMultiplier}. */
    public static double ceeWattsPerSu(double rotorStressMultiplier) {
        return 1.0 / rotorStressMultiplier;
    }
}
