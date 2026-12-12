package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client &rarr; server: a Thermostat's label, whether it is an auxiliary thermometer, and whether it leaves doors into its own network out of its escape warnings. */
public record ThermostatIdentityPacket(BlockPos pos, String label, boolean thermometer, boolean ignoreNetworkDoors) implements CustomPacketPayload {
    public static final Type<ThermostatIdentityPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_identity"));

    public static final StreamCodec<ByteBuf, ThermostatIdentityPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatIdentityPacket::pos,
            ByteBufCodecs.stringUtf8(ThermostatBlockEntity.MAX_LABEL * 4), ThermostatIdentityPacket::label,
            ByteBufCodecs.BOOL, ThermostatIdentityPacket::thermometer,
            ByteBufCodecs.BOOL, ThermostatIdentityPacket::ignoreNetworkDoors,
            ThermostatIdentityPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatIdentityPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            thermostat.applyIdentity(packet.label(), packet.thermometer(), packet.ignoreNetworkDoors());
        }
    }
}
