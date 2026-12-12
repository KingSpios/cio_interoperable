package com.cio.createinteroperable.thermal.thermostat.client;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket;

/**
 * Client side: the latest floor plan the server sent for a Thermostat ({@link ThermostatMapPacket}), the notice it
 * carried (shown for a few seconds), and the in-world leak overlay switched on from the MAP tab (drawn by
 * {@link ThermostatLeakOverlayClient}, which keeps asking for fresh plans while it is on). Plain data, no client classes.
 */
public final class ThermostatMapClient {
    /** The overlay switches itself off after this long, ms (5 min). */
    static final long OVERLAY_MILLIS = 5 * 60 * 1000;

    @Nullable
    private static ThermostatMapPacket latest;
    private static long noticeUntil;
    private static String notice = "";
    @Nullable
    private static BlockPos overlayPos;
    private static long overlayUntil;

    private ThermostatMapClient() {
    }

    public static void accept(ThermostatMapPacket packet) {
        latest = packet;
        if (!packet.notice().isEmpty()) {
            notice = packet.notice();
            noticeUntil = System.currentTimeMillis() + 4000;
        }
    }

    /** The map for the thermostat at {@code pos}, or null when none has arrived yet. */
    @Nullable
    static ThermostatMapPacket mapFor(BlockPos pos) {
        ThermostatMapPacket map = latest;
        return map != null && map.pos().equals(pos) ? map : null;
    }

    /** The notice to show right now (a lang key), or null. */
    @Nullable
    static String notice() {
        return System.currentTimeMillis() < noticeUntil ? notice : null;
    }

    /** The panel closed: forget its map, unless the leak overlay still draws from it. */
    static void clear() {
        if (overlayPos() == null) {
            latest = null;
        }
        noticeUntil = 0;
    }

    // --- the in-world leak overlay ---

    /** Turns the red leak overlay for the thermostat at {@code pos} on or off. */
    static void setOverlay(BlockPos pos, boolean on) {
        overlayPos = on ? pos.immutable() : null;
        overlayUntil = on ? System.currentTimeMillis() + OVERLAY_MILLIS : 0;
    }

    /** The thermostat whose leaks are being shown in the world, or null. */
    @Nullable
    static BlockPos overlayPos() {
        if (overlayPos != null && System.currentTimeMillis() > overlayUntil) {
            overlayPos = null;
        }
        return overlayPos;
    }

    static boolean overlayOn(BlockPos pos) {
        return pos.equals(overlayPos());
    }

    /** The leaks to draw in the world right now (empty when the overlay is off or nothing has arrived). */
    static List<ThermostatMapPacket.Leak> overlayLeaks() {
        BlockPos pos = overlayPos();
        ThermostatMapPacket map = latest;
        return pos != null && map != null && map.pos().equals(pos) ? map.leaks() : List.of();
    }
}
