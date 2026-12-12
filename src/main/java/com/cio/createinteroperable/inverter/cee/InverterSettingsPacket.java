package com.cio.createinteroperable.inverter.cee;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: one of the DC to AC Inverter's settings changed, from its panel or its
 * frequency knob: {@link #ENABLED} (value 0/1), {@link #FREQUENCY} (Hz), {@link #SETPOINT}
 * (phase volts, 0 = follow the DC input), {@link #SEQUENCE} (0 ABC, 1 ACB) or {@link #OVERRIDE} (0/1).
 */
public record InverterSettingsPacket(BlockPos pos, int setting, double value) implements CustomPacketPayload {
    public static final int ENABLED = 0;
    public static final int FREQUENCY = 1;
    public static final int SETPOINT = 2;
    public static final int SEQUENCE = 3;
    /** 0/1: run its own grid whatever is on the output (the switch under the panel's cover). */
    public static final int OVERRIDE = 4;

    public static final Type<InverterSettingsPacket> TYPE = new Type<>(CreateInteroperable.rl("inverter_settings"));

    public static final StreamCodec<ByteBuf, InverterSettingsPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, InverterSettingsPacket::pos,
            ByteBufCodecs.VAR_INT, InverterSettingsPacket::setting,
            ByteBufCodecs.DOUBLE, InverterSettingsPacket::value,
            InverterSettingsPacket::new);

    public static InverterSettingsPacket frequency(BlockPos pos, double hz) {
        return new InverterSettingsPacket(pos, FREQUENCY, hz);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(InverterSettingsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (!(player.level().getBlockEntity(packet.pos()) instanceof InverterBlockEntity inverter) || !Double.isFinite(packet.value())) {
            return;
        }
        switch (packet.setting()) {
            case ENABLED -> inverter.setEnabled(packet.value() != 0);
            case FREQUENCY -> inverter.setFrequency(packet.value());
            case SETPOINT -> inverter.setSetpoint((int) Math.round(packet.value()));
            case SEQUENCE -> inverter.setReversed(packet.value() != 0);
            case OVERRIDE -> inverter.setOverride(packet.value() != 0);
            default -> {
            }
        }
    }
}
