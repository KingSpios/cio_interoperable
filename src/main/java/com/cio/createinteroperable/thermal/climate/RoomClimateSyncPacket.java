package com.cio.createinteroperable.thermal.climate;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.cio.createinteroperable.thermal.climate.client.RoomClimateSyncClient;

/**
 * Server &rarr; client, about once a second: the climate rooms near this player, replacing what the client had
 * ({@link RoomClimateSyncClient}). A room's cells are only included when this client doesn't have that version yet.
 * Sent only while Legendary Survival Overhaul is the temperature mod in use, whose thermometer reads on the client.
 *
 * @param feet     where the server has the player, for {@code surfaceC}
 * @param surfaceC what device surfaces add right at the player
 */
public record RoomClimateSyncPacket(List<Room> rooms, BlockPos feet, float surfaceC) implements CustomPacketPayload {

    /** @param cells the room's cells as {@link BlockPos#asLong}; null when the client already has this version */
    public record Room(int id, int version, float offsetC, int minY, int maxY, long @Nullable [] cells) {
    }

    public static final Type<RoomClimateSyncPacket> TYPE = new Type<>(CreateInteroperable.rl("room_climate_sync"));

    public static final StreamCodec<FriendlyByteBuf, RoomClimateSyncPacket> STREAM_CODEC =
            StreamCodec.of(RoomClimateSyncPacket::write, RoomClimateSyncPacket::read);

    private static void write(FriendlyByteBuf buf, RoomClimateSyncPacket packet) {
        buf.writeVarInt(packet.rooms.size());
        for (Room room : packet.rooms) {
            buf.writeVarInt(room.id);
            buf.writeVarInt(room.version);
            buf.writeFloat(room.offsetC);
            buf.writeVarInt(room.minY);
            buf.writeVarInt(room.maxY);
            buf.writeBoolean(room.cells != null);
            if (room.cells != null) {
                buf.writeLongArray(room.cells);
            }
        }
        buf.writeBlockPos(packet.feet);
        buf.writeFloat(packet.surfaceC);
    }

    private static RoomClimateSyncPacket read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<Room> rooms = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = buf.readVarInt();
            int version = buf.readVarInt();
            float offsetC = buf.readFloat();
            int minY = buf.readVarInt();
            int maxY = buf.readVarInt();
            rooms.add(new Room(id, version, offsetC, minY, maxY, buf.readBoolean() ? buf.readLongArray() : null));
        }
        return new RoomClimateSyncPacket(rooms, buf.readBlockPos(), buf.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RoomClimateSyncPacket packet, IPayloadContext context) {
        RoomClimateSyncClient.accept(packet);
    }
}
