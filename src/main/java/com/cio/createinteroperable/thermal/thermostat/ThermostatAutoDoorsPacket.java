package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the Thermostat MAP tab's AUTO DOORS switch: the zone's doors close 4 s after they open
 * ({@link ThermostatBlockEntity#applyAutoDoors}).
 */
public record ThermostatAutoDoorsPacket(BlockPos pos, boolean autoDoors) implements CustomPacketPayload {
    public static final Type<ThermostatAutoDoorsPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_auto_doors"));

    public static final StreamCodec<ByteBuf, ThermostatAutoDoorsPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatAutoDoorsPacket::pos,
            ByteBufCodecs.BOOL, ThermostatAutoDoorsPacket::autoDoors,
            ThermostatAutoDoorsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatAutoDoorsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            thermostat.applyAutoDoors(packet.autoDoors());
        }
    }
}
