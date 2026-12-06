package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: a click on the Thermostat's MAP tab. {@code join} true adds the room holding {@code cell} to the
 * thermostat's zone, false takes it out. The server answers with a fresh map, carrying why a join was refused.
 */
public record ThermostatZonePacket(BlockPos pos, BlockPos cell, boolean join) implements CustomPacketPayload {
    public static final Type<ThermostatZonePacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_zone"));

    public static final StreamCodec<ByteBuf, ThermostatZonePacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatZonePacket::pos,
            BlockPos.STREAM_CODEC, ThermostatZonePacket::cell,
            ByteBufCodecs.BOOL, ThermostatZonePacket::join,
            ThermostatZonePacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatZonePacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator() || !player.level().isLoaded(packet.pos())
                || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        String refusal = "";
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            String why = thermostat.applyZone(packet.cell(), packet.join());
            refusal = why == null ? "" : why;
        }
        ThermostatMapRequestPacket.sendMap(context, packet.pos(), refusal);
    }
}
