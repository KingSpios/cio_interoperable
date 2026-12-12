package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.thermal.TemperatureMods;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Sends each player the climate rooms near them, once per room step, while Legendary Survival Overhaul is the
 * temperature mod in use ({@link RoomClimateSyncPacket}). Cells go out only when that player doesn't have the room's
 * current version; a player with no rooms near gets one empty packet and then nothing.
 */
final class RoomClimateSync {
    /** Rooms this far around the player (blocks) are sent: a framed thermometer can be read from across a large room. */
    private static final double REACH = 48.0;

    /** Per player: the room ids they hold and the cell version of each. */
    private static final Map<ServerPlayer, Map<Integer, Integer>> KNOWN = new WeakHashMap<>();

    private RoomClimateSync() {
    }

    static void tick(ServerLevel level) {
        if (level.getGameTime() % ClimateBalance.STEP_TICKS != 0 || level.players().isEmpty()
                || !TemperatureMods.usingLegendarySurvival()) {
            return;
        }
        List<ClimateRoom> rooms = RoomClimates.roomsOf(level);
        for (ServerPlayer player : level.players()) {
            send(level, player, rooms);
        }
    }

    private static void send(ServerLevel level, ServerPlayer player, List<ClimateRoom> rooms) {
        Map<Integer, Integer> known = KNOWN.get(player);
        Vec3 at = player.position();
        Map<Integer, Integer> holds = new HashMap<>();
        List<RoomClimateSyncPacket.Room> nearby = new ArrayList<>();
        for (ClimateRoom room : rooms) {
            if (room.removed || !room.bounds.inflate(REACH).contains(at)) {
                continue;
            }
            Integer sent = known == null ? null : known.get(room.syncId);
            long[] cells = sent != null && sent == room.cellsVersion
                    ? null
                    : room.cellList.stream().mapToLong(BlockPos::asLong).toArray();
            nearby.add(new RoomClimateSyncPacket.Room(room.syncId, room.cellsVersion, (float) room.feltOffsetC(),
                    (int) room.bounds.minY, (int) room.bounds.maxY - 1, cells));
            holds.put(room.syncId, room.cellsVersion);
        }
        if (nearby.isEmpty() && known != null && known.isEmpty()) {
            return;
        }
        KNOWN.put(player, holds);
        BlockPos feet = player.blockPosition();
        PacketDistributor.sendToPlayer(player,
                new RoomClimateSyncPacket(nearby, feet, (float) RoomClimates.surfaceOffsetCAt(level, feet)));
    }
}
