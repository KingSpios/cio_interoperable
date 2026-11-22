package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the Radio Telephone Interconnect's PING button was pressed, to ping the
 * interconnect(s) with station ID {@code target} ({@link CommsRelayBlockEntity#ping}). The answer
 * comes back on the block entity's own sync.
 */
public record CommsRelayPingPacket(BlockPos pos, int target) implements CustomPacketPayload {

    public static final Type<CommsRelayPingPacket> TYPE = new Type<>(CreateInteroperable.rl("comms_relay_ping"));

    public static final StreamCodec<ByteBuf, CommsRelayPingPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CommsRelayPingPacket::pos,
            ByteBufCodecs.VAR_INT, CommsRelayPingPacket::target,
            CommsRelayPingPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CommsRelayPingPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof CommsRelayBlockEntity relay) {
            relay.ping(packet.target());
        }
    }
}
