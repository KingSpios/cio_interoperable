package com.cio.createinteroperable.thermal.steam;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.cio.createinteroperable.thermal.steam.client.ChimneySteamClient;

/**
 * Server &rarr; client, every {@link ChimneySteam#SEND_INTERVAL_TICKS} ticks while a chimney stack vents piped steam:
 * the stack's top block and how hard it vents (0..1). The client keeps puffing white smoke there until the next
 * message is overdue ({@link ChimneySteamClient}).
 */
public record ChimneySteamPacket(BlockPos top, float strength) implements CustomPacketPayload {

    public static final Type<ChimneySteamPacket> TYPE = new Type<>(CreateInteroperable.rl("chimney_steam"));

    public static final StreamCodec<ByteBuf, ChimneySteamPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ChimneySteamPacket::top,
            ByteBufCodecs.FLOAT, ChimneySteamPacket::strength,
            ChimneySteamPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ChimneySteamPacket packet, IPayloadContext context) {
        ChimneySteamClient.vent(packet.top(), packet.strength());
    }
}
