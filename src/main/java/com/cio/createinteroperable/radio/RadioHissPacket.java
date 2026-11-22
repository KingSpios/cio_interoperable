package com.cio.createinteroperable.radio;

import com.cio.createinteroperable.radio.client.RadioHissClient;
import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * Server &rarr; client: the Electric Speakers near the player that hiss right now (a radio
 * modem feeding them is on but has nothing to play); speakers missing from the list stop.
 */
public record RadioHissPacket(List<BlockPos> speakers) implements CustomPacketPayload {

    /** Most speakers one packet carries; the nearest are kept. */
    public static final int MAX = 64;

    public static final Type<RadioHissPacket> TYPE = new Type<>(CreateInteroperable.rl("radio_hiss"));

    public static final StreamCodec<ByteBuf, RadioHissPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), RadioHissPacket::speakers,
            RadioHissPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioHissPacket packet, IPayloadContext context) {
        RadioHissClient.accept(packet.speakers());
    }
}
