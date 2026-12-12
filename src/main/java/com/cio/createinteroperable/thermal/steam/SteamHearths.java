package com.cio.createinteroperable.thermal.steam;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every currently-loaded, working {@link SteamHearth}, so {@link CatSteamHearthGoal}
 * can find nearby ones without a block-by-block world scan. Each heater re-adds
 * itself (idempotently) every tick rather than being removed through a lifecycle
 * hook: the weak set lets an unloaded or discarded one fall out on its own.
 * Single-threaded (server tick), so no synchronization.
 */
public final class SteamHearths {
    private static final Set<SteamHearth> ACTIVE = Collections.newSetFromMap(new WeakHashMap<>());

    private SteamHearths() {
    }

    public static void add(SteamHearth hearth) {
        ACTIVE.add(hearth);
    }

    /** @return a point-in-time copy, safe to iterate while other heaters keep ticking. */
    public static List<SteamHearth> snapshot() {
        return new ArrayList<>(ACTIVE);
    }
}
