package com.cio.createinteroperable.trafficsignal;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * The server's ticks per second as the TPS Signal shows it, measured the way Spark measures it: the ticks that
 * really ran in the last few seconds of wall-clock time, capped at the tick rate (normally 20).
 *
 * <p>Since 0.1.93. Before, it was {@code 1000 / average mspt} from the server's own tick-time average, which
 * leaves out work done between ticks (chunk generation, Distant Horizons, C2ME tasks): a server running 2 ticks a
 * second showed 20.</p>
 *
 * <p>{@link #onTick} stamps every server tick into a ring buffer holding a minute and a bit; each window's value
 * is worked out at most once per {@link #REFRESH_TICKS} ticks and shared by every signal using that window.</p>
 */
public final class ServerTps {
    /** The averaging windows the signal's screen offers (seconds); {@link #DEFAULT_WINDOW} when none is set. */
    public static final int[] WINDOWS = {1, 3, 5, 10, 30, 60};
    public static final int DEFAULT_WINDOW = 5;
    /** How often a window's shared value is worked out again (server ticks). */
    static final int REFRESH_TICKS = 10;
    /** A TPS this close under a whole number counts as that number (19.97 shows as 20). */
    private static final double ROUND_UP = 0.05;
    /** Tick stamps kept: more than the longest window at full speed. */
    private static final int CAPACITY = 2048;

    private static final long[] STAMPS = new long[CAPACITY];
    /** Ticks stamped so far (the next slot is {@code count % CAPACITY}). */
    private static long count;
    private static final Map<Integer, double[]> CACHE = new HashMap<>();
    private static long serverTicks;

    private ServerTps() {
    }

    /** Hooks the tick stamp and the reset on world start into the game event bus. */
    static void register(IEventBus gameBus) {
        gameBus.addListener(ServerTps::onTick);
        gameBus.addListener(ServerTps::onStarting);
    }

    private static void onStarting(ServerStartingEvent event) {
        synchronized (STAMPS) {
            count = 0;
            CACHE.clear();
        }
    }

    private static void onTick(ServerTickEvent.Post event) {
        synchronized (STAMPS) {
            STAMPS[(int) (count % CAPACITY)] = System.nanoTime();
            count++;
            serverTicks++;
        }
    }

    /** The nearest offered window to {@code seconds}. */
    public static int clampWindow(int seconds) {
        int best = WINDOWS[0];
        for (int w : WINDOWS) {
            if (Math.abs(w - seconds) < Math.abs(best - seconds)) {
                best = w;
            }
        }
        return best;
    }

    /** The server's TPS over the last {@code windowSeconds} of real time (0..tick rate). */
    public static double read(MinecraftServer server, int windowSeconds) {
        double rate = server.tickRateManager().tickrate();
        synchronized (STAMPS) {
            double[] cached = CACHE.get(windowSeconds);
            if (cached != null && serverTicks - (long) cached[1] < REFRESH_TICKS && serverTicks >= (long) cached[1]) {
                return cached[0];
            }
            double tps = measure(windowSeconds, rate);
            CACHE.put(windowSeconds, new double[]{tps, serverTicks});
            return tps;
        }
    }

    /** Ticks stamped within the window, per second; with less history than the window, over the history there is. */
    private static double measure(int windowSeconds, double rate) {
        if (count < 2) {
            return rate;
        }
        long now = System.nanoTime();
        long windowNanos = windowSeconds * 1_000_000_000L;
        long kept = Math.min(count, CAPACITY);
        int inWindow = 0;
        long oldest = now;
        for (long i = 1; i <= kept; i++) {
            long stamp = STAMPS[(int) ((count - i) % CAPACITY)];
            if (now - stamp > windowNanos) {
                break;
            }
            inWindow++;
            oldest = stamp;
        }
        double span;
        if (inWindow < kept || kept == CAPACITY) {
            span = windowNanos / 1.0E9;                       // the window is full of history
        } else {
            span = Math.max(1.0E-3, (now - oldest) / 1.0E9);  // just started: the history there is
            inWindow = Math.max(0, inWindow - 1);
        }
        return Math.min(rate, inWindow / span);
    }

    /** {@code tps} as the whole number the display and the aspect ranges use (rounded down, 0..99). */
    public static int whole(double tps) {
        return Math.max(0, Math.min(99, (int) Math.floor(tps + ROUND_UP)));
    }
}
