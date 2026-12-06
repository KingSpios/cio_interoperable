package com.cio.createinteroperable.thermal.climate.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;
import com.cio.createinteroperable.thermal.climate.RoomClimateSyncPacket;

/**
 * The client's copy of the climate rooms near the player, so a Legendary Survival Overhaul thermometer (held or in an
 * item frame) and its cold breath, which read on the client, see the room. Uses no client-only type, so the common LSO
 * modifier can call it; it stays empty on a dedicated server.
 */
public final class RoomClimateSyncClient {
    private record KnownRoom(int version, float offsetC, int minY, int maxY, LongOpenHashSet cells) {
    }

    /** Replaced wholesale on every packet, never mutated. */
    private static volatile Map<Integer, KnownRoom> rooms = Map.of();
    private static volatile BlockPos surfaceAt = BlockPos.ZERO;
    private static volatile float surfaceC;

    private RoomClimateSyncClient() {
    }

    public static void accept(RoomClimateSyncPacket packet) {
        Map<Integer, KnownRoom> previous = rooms;
        Map<Integer, KnownRoom> next = new HashMap<>();
        for (RoomClimateSyncPacket.Room room : packet.rooms()) {
            LongOpenHashSet cells;
            if (room.cells() != null) {
                cells = new LongOpenHashSet(room.cells());
            } else {
                KnownRoom old = previous.get(room.id());
                if (old == null || old.version != room.version()) {
                    continue;
                }
                cells = old.cells;
            }
            next.put(room.id(), new KnownRoom(room.version(), room.offsetC(), room.minY(), room.maxY(), cells));
        }
        rooms = next;
        surfaceAt = packet.feet();
        surfaceC = packet.surfaceC();
    }

    /** Degrees C CIO's rooms add at {@code pos} (feet, or the head cell above them), device surfaces next to the player included. */
    public static double offsetCAt(BlockPos pos) {
        double offset = 0.0;
        for (KnownRoom room : rooms.values()) {
            if (room.cells.contains(pos.asLong()) || room.cells.contains(pos.above().asLong())) {
                offset = room.offsetC; // already the room as its thermostats read it (feltOffsetC), at any height
                break;
            }
        }
        BlockPos near = surfaceAt;
        boolean atPlayer = Math.abs(pos.getX() - near.getX()) <= 1
                && Math.abs(pos.getY() - near.getY()) <= 1
                && Math.abs(pos.getZ() - near.getZ()) <= 1;
        return atPlayer ? offset + surfaceC : offset;
    }
}
