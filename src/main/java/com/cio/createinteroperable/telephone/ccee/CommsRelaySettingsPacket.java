package com.cio.createinteroperable.telephone.ccee;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the Radio Telephone Interconnect's screen was changed: label, area code
 * ({@link CommsRelayBlockEntity#ANY_AREA} for every area), the on/off switch, the station ID and
 * the lock ({@link CommsRelayBlockEntity#NO_ID} for none) and Keep Chunk Loaded. The band and level go as a
 * {@link com.cio.createinteroperable.telephone.RadioTuningPacket}, a ping as a {@link CommsRelayPingPacket}.
 */
public record CommsRelaySettingsPacket(BlockPos pos, String label, int areaCode, boolean enabled, int stationId, int lockId,
                                       boolean keepLoaded)
        implements CustomPacketPayload {

    public static final Type<CommsRelaySettingsPacket> TYPE = new Type<>(CreateInteroperable.rl("comms_relay_settings"));

    private static final StreamCodec<ByteBuf, String> LABEL = ByteBufCodecs.stringUtf8(CommsRelayBlockEntity.MAX_LABEL * 4);

    /** Written out by hand: seven fields, one more than {@code StreamCodec.composite} takes. */
    public static final StreamCodec<ByteBuf, CommsRelaySettingsPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                BlockPos.STREAM_CODEC.encode(buf, packet.pos());
                LABEL.encode(buf, packet.label());
                ByteBufCodecs.VAR_INT.encode(buf, packet.areaCode());
                ByteBufCodecs.BOOL.encode(buf, packet.enabled());
                ByteBufCodecs.VAR_INT.encode(buf, packet.stationId());
                ByteBufCodecs.VAR_INT.encode(buf, packet.lockId());
                ByteBufCodecs.BOOL.encode(buf, packet.keepLoaded());
            },
            buf -> new CommsRelaySettingsPacket(BlockPos.STREAM_CODEC.decode(buf), LABEL.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CommsRelaySettingsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof CommsRelayBlockEntity relay) {
            relay.setLabel(packet.label());
            relay.setAreaCode(packet.areaCode());
            relay.setEnabled(packet.enabled());
            relay.setStationId(packet.stationId());
            relay.setLockId(packet.lockId());
            relay.setKeepChunkLoaded(packet.keepLoaded());
        }
    }
}
