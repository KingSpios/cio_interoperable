package com.newclear.ccceaddon.util;

import com.newclear.ccceaddon.block.entity.CEERadioStation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * COMPILE-ONLY STUB (see CEEPeripheralSource): the addon's per-dimension radio registry.
 * Transmitters register every few ticks while they can transmit and are forgotten 40
 * ticks after their last refresh; the RF probe and {@link #covering} read them. Only a
 * Radio Modem's position {@link #resolve}s to a station. Signatures from its 1.0.0+314b2cb jar.
 */
public final class CEERadioNet {
    private CEERadioNet() {
    }

    public static void transmitting(ServerLevel level, BlockPos pos, int half, int channel, double reach, List<Vec3> txAntennas) {
        throw new AssertionError("stub");
    }

    public static void notTransmitting(ServerLevel level, BlockPos pos, int half) {
        throw new AssertionError("stub");
    }

    /** Registered transmitters on {@code channel} (any, if negative) whose nominal reach + 16 covers {@code at}, nearest first. */
    public static List<Covering> covering(ServerLevel level, Vec3 at, int channel) {
        throw new AssertionError("stub");
    }

    /** Listening modem halves on {@code channel} with an RX antenna within {@code reach} + 16 of any of {@code from}. */
    public static List<Key> hits(ServerLevel level, BlockPos exclude, int excludeHalf, int channel, List<Vec3> from, double reach) {
        throw new AssertionError("stub");
    }

    /** The Radio Modem station at {@code key}, or null (not loaded, not a modem). */
    public static CEERadioStation resolve(ServerLevel level, Key key) {
        throw new AssertionError("stub");
    }

    public record Covering(Key key, int channel, double distance) {
    }

    public record Key(BlockPos pos, int half) {
    }
}
