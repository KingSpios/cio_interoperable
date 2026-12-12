package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: a radio telephone's settings screen was saved with "keep chunk
 * loaded" ticked or not. Ignored by phones without a radio.
 */
public record RadioKeepLoadedPacket(BlockPos pos, boolean keep) implements CustomPacketPayload {

    public static final Type<RadioKeepLoadedPacket> TYPE = new Type<>(CreateInteroperable.rl("radio_keep_loaded"));

    public static final StreamCodec<ByteBuf, RadioKeepLoadedPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioKeepLoadedPacket::pos,
            ByteBufCodecs.BOOL, RadioKeepLoadedPacket::keep,
            RadioKeepLoadedPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioKeepLoadedPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof TelephoneNode phone && phone.radioTuning() != null) {
            phone.setKeepChunkLoaded(packet.keep());
        }
    }
}
