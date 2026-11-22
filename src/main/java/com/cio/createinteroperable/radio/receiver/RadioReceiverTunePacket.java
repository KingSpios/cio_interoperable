package com.cio.createinteroperable.radio.receiver;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client &rarr; server: the radio receiver at {@code pos} was tuned (channel 0-6000, volume 0-10) on its screen. */
public record RadioReceiverTunePacket(BlockPos pos, int channel, int volume) implements CustomPacketPayload {

    public static final Type<RadioReceiverTunePacket> TYPE = new Type<>(CreateInteroperable.rl("radio_receiver_tune"));

    public static final StreamCodec<ByteBuf, RadioReceiverTunePacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioReceiverTunePacket::pos,
            ByteBufCodecs.VAR_INT, RadioReceiverTunePacket::channel,
            ByteBufCodecs.VAR_INT, RadioReceiverTunePacket::volume,
            RadioReceiverTunePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioReceiverTunePacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && !player.isSpectator()) {
            ReceiverBlocks.INSTANCE.retune(player, packet.pos(), new ReceiverSettings.Tuning(packet.channel(), packet.volume()));
        }
    }
}
