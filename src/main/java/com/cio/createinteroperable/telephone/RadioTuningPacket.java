package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: a radio telephone's settings screen (or its frequency dial) was
 * saved with this band (start channel, width) and transmit level. Ignored by phones without a radio ({@link TelephoneNode#radioTuning()} null).
 * Also tunes a {@link RadioTunable} (the Radio Telephone Interconnect's knobs and screen).
 */
public record RadioTuningPacket(BlockPos pos, int channel, int level, int width) implements CustomPacketPayload {

    public static final Type<RadioTuningPacket> TYPE = new Type<>(CreateInteroperable.rl("radio_tuning"));

    public static final StreamCodec<ByteBuf, RadioTuningPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioTuningPacket::pos,
            ByteBufCodecs.VAR_INT, RadioTuningPacket::channel,
            ByteBufCodecs.VAR_INT, RadioTuningPacket::level,
            ByteBufCodecs.VAR_INT, RadioTuningPacket::width,
            RadioTuningPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioTuningPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        var be = player.level().getBlockEntity(packet.pos());
        RadioTuning tuning = new RadioTuning(packet.channel(), packet.level(), packet.width());
        if (be instanceof TelephoneNode phone && phone.radioTuning() != null) {
            phone.setRadioTuning(tuning);
        } else if (be instanceof RadioTunable tunable) {
            tunable.setRadioTuning(tuning);
        }
    }
}
