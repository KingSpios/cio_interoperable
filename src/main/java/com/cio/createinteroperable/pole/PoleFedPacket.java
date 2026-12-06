package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import com.cio.createinteroperable.pole.client.PoleFedClient;

/** Server to client, every few ticks: the devices drawing from a Utility Pole feed and the voltage they get, for the look-at readout. */
public record PoleFedPacket(List<Entry> entries) implements CustomPacketPayload {
    public static final int MAX = 512;

    public record Entry(BlockPos pos, float volts) {
        public static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Entry::pos,
                ByteBufCodecs.FLOAT, Entry::volts,
                Entry::new);
    }

    public static final Type<PoleFedPacket> TYPE = new Type<>(CreateInteroperable.rl("pole_fed"));
    public static final StreamCodec<ByteBuf, PoleFedPacket> STREAM_CODEC = StreamCodec.composite(
            Entry.CODEC.apply(ByteBufCodecs.list(MAX)), PoleFedPacket::entries,
            PoleFedPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PoleFedPacket packet, IPayloadContext context) {
        PoleFedClient.accept(packet.entries());
    }
}
