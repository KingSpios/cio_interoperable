package com.cio.createinteroperable.goggles;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.goggles.client.RadioGogglesClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** Server &rarr; client, to a player wearing Radio Goggles: the antennas near them on the air right now. */
public record RadioEmittersPacket(List<RadioEmitter> emitters) implements CustomPacketPayload {

    /** Most emitters one packet carries; the nearest are kept. */
    public static final int MAX = 256;

    public static final Type<RadioEmittersPacket> TYPE = new Type<>(CreateInteroperable.rl("radio_emitters"));

    public static final StreamCodec<ByteBuf, RadioEmittersPacket> STREAM_CODEC = StreamCodec.composite(
            RadioEmitter.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)), RadioEmittersPacket::emitters,
            RadioEmittersPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioEmittersPacket packet, IPayloadContext context) {
        RadioGogglesClient.accept(packet.emitters());
    }
}
