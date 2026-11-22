package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client -&gt; server: a Radio Telephone's route ({@link RadioRouting#DIRECT} / {@code RTI} /
 * {@code OFF}) and interconnect lock were set on its screen; with {@code ping}, its PING RTI key
 * was pressed as well.
 */
public record RadioRoutePacket(BlockPos pos, int route, int lock, boolean ping) implements CustomPacketPayload {
    public static final Type<RadioRoutePacket> TYPE = new Type<>(CreateInteroperable.rl("radio_route"));
    public static final StreamCodec<ByteBuf, RadioRoutePacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioRoutePacket::pos,
            ByteBufCodecs.VAR_INT, RadioRoutePacket::route,
            ByteBufCodecs.VAR_INT, RadioRoutePacket::lock,
            ByteBufCodecs.BOOL, RadioRoutePacket::ping,
            RadioRoutePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RadioRoutePacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof RadioRouting phone) {
            phone.setRouting(packet.route(), packet.lock());
            if (packet.ping()) {
                phone.pingRti();
            }
        }
    }
}
