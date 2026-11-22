package com.cio.createinteroperable.radio.receiver;

import com.cio.createinteroperable.radio.client.RadioReceiverScreen;
import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server &rarr; client: open the tuning screen of the radio receiver at {@code pos} ({@link ReceiverBlocks}); whether it has power. */
public record RadioReceiverOpenPacket(BlockPos pos, int channel, int volume, boolean powered) implements CustomPacketPayload {

    public static final Type<RadioReceiverOpenPacket> TYPE = new Type<>(CreateInteroperable.rl("radio_receiver_open"));

    public static final StreamCodec<ByteBuf, RadioReceiverOpenPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioReceiverOpenPacket::pos,
            ByteBufCodecs.VAR_INT, RadioReceiverOpenPacket::channel,
            ByteBufCodecs.VAR_INT, RadioReceiverOpenPacket::volume,
            ByteBufCodecs.BOOL, RadioReceiverOpenPacket::powered,
            RadioReceiverOpenPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioReceiverOpenPacket packet, IPayloadContext context) {
        RadioReceiverScreen.open(packet.pos(), packet.channel(), packet.volume(), packet.powered());
    }
}
