package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the Thermostat panel's TURBO switch. TURBO is the HVAC units' own setting, so the thermostat
 * sets it on every unit serving its zone ({@link ThermostatBlockEntity#applyTurbo}).
 */
public record ThermostatTurboPacket(BlockPos pos, boolean turbo) implements CustomPacketPayload {
    public static final Type<ThermostatTurboPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_turbo"));

    public static final StreamCodec<ByteBuf, ThermostatTurboPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatTurboPacket::pos,
            ByteBufCodecs.BOOL, ThermostatTurboPacket::turbo,
            ThermostatTurboPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatTurboPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            thermostat.applyTurbo(packet.turbo());
        }
    }
}
