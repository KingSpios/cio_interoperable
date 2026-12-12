package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: a Thermostat's settings from its knob or its panel: on/off, the set temperature (C, a float
 * so whole steps in F survive) and whether it reads in Fahrenheit. The thermostat copies them to the other
 * thermostats of its room ({@link ThermostatBlockEntity#applySettings}).
 */
public record ThermostatSettingsPacket(BlockPos pos, boolean on, float setpointC, boolean fahrenheit) implements CustomPacketPayload {
    public static final Type<ThermostatSettingsPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_settings"));

    public static final StreamCodec<ByteBuf, ThermostatSettingsPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatSettingsPacket::pos,
            ByteBufCodecs.BOOL, ThermostatSettingsPacket::on,
            ByteBufCodecs.FLOAT, ThermostatSettingsPacket::setpointC,
            ByteBufCodecs.BOOL, ThermostatSettingsPacket::fahrenheit,
            ThermostatSettingsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatSettingsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            thermostat.applySettings(packet.on(), packet.setpointC(), packet.fahrenheit());
        }
    }
}
