package com.cio.createinteroperable.radio.bling.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client &rarr; server: the Bling Radio at {@code pos} was turned by its knobs (channel 0-6000, volume 0-10, on/off). */
public record RadioBlingTunePacket(BlockPos pos, int channel, int volume, boolean on) implements CustomPacketPayload {

    public static final Type<RadioBlingTunePacket> TYPE = new Type<>(CreateInteroperable.rl("radio_bling_tune"));

    public static final StreamCodec<ByteBuf, RadioBlingTunePacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioBlingTunePacket::pos,
            ByteBufCodecs.VAR_INT, RadioBlingTunePacket::channel,
            ByteBufCodecs.VAR_INT, RadioBlingTunePacket::volume,
            ByteBufCodecs.BOOL, RadioBlingTunePacket::on,
            RadioBlingTunePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioBlingTunePacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()
                || !player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 8)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof RadioBlingBlockEntity radio) {
            radio.setControls(player, packet.channel(), packet.volume(), packet.on());
        }
    }
}
