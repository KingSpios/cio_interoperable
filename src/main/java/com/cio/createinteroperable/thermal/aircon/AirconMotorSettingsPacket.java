package com.cio.createinteroperable.thermal.aircon;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the HVAC panel's whole programme: power, mode (an {@link AirconMotorUnit.Mode} ordinal: AUTO,
 * COOL or HEAT), the set temperature (-40 to 25 C, as a float), the supply voltage (index into
 * {@link AirconMotorUnit#VOLTS}), Fahrenheit, which end of the line supplies (east in the model frame), and whether
 * duct heaters may be used.
 */
public record AirconMotorSettingsPacket(BlockPos pos, int flags, int mode, float setpointC, int voltageIndex)
        implements CustomPacketPayload {
    private static final int ON = 1, FAHRENHEIT = 2, SUPPLY_EAST = 4, AUX_HEAT = 8, TURBO = 16;

    public AirconMotorSettingsPacket(BlockPos pos, boolean on, int mode, float setpointC, int voltageIndex, boolean fahrenheit,
                                     boolean supplyEast, boolean auxHeat, boolean turbo) {
        this(pos, (on ? ON : 0) | (fahrenheit ? FAHRENHEIT : 0) | (supplyEast ? SUPPLY_EAST : 0) | (auxHeat ? AUX_HEAT : 0)
                | (turbo ? TURBO : 0), mode, setpointC, voltageIndex);
    }

    /** TURBO: flat out until the rooms reach the setting. */
    public boolean turbo() {
        return (flags & TURBO) != 0;
    }

    /** Duct heaters allowed. */
    public boolean auxHeat() {
        return (flags & AUX_HEAT) != 0;
    }

    public boolean on() {
        return (flags & ON) != 0;
    }

    public boolean fahrenheit() {
        return (flags & FAHRENHEIT) != 0;
    }

    public boolean supplyEast() {
        return (flags & SUPPLY_EAST) != 0;
    }

    public static final Type<AirconMotorSettingsPacket> TYPE = new Type<>(CreateInteroperable.rl("aircon_motor_settings"));

    public static final StreamCodec<ByteBuf, AirconMotorSettingsPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AirconMotorSettingsPacket::pos,
            ByteBufCodecs.VAR_INT, AirconMotorSettingsPacket::flags,
            ByteBufCodecs.VAR_INT, AirconMotorSettingsPacket::mode,
            ByteBufCodecs.FLOAT, AirconMotorSettingsPacket::setpointC,
            ByteBufCodecs.VAR_INT, AirconMotorSettingsPacket::voltageIndex,
            AirconMotorSettingsPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AirconMotorSettingsPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof AirconMotorBottomInfo motor) {
            motor.unit().apply(packet.on(), AirconMotorUnit.Mode.of(packet.mode()), packet.setpointC(), packet.voltageIndex(),
                    packet.fahrenheit(), packet.supplyEast(), packet.auxHeat(), packet.turbo());
            player.level().getBlockEntity(packet.pos()).setChanged();
            if (player.level().getBlockEntity(packet.pos()) instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity smart) {
                smart.sendData();
            }
        }
    }
}
