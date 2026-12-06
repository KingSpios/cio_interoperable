package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.thermal.climate.RoomParticles;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the Thermostat EFFECTS tab's choice of how much of the zone's in-room particles are drawn
 * ({@link RoomParticles} by ordinal, {@link ThermostatBlockEntity#applyParticles}).
 */
public record ThermostatParticlesPacket(BlockPos pos, int particles) implements CustomPacketPayload {
    public static final Type<ThermostatParticlesPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_particles"));

    public static final StreamCodec<ByteBuf, ThermostatParticlesPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ThermostatParticlesPacket::pos,
            ByteBufCodecs.VAR_INT, ThermostatParticlesPacket::particles,
            ThermostatParticlesPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatParticlesPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof ThermostatBlockEntity thermostat) {
            thermostat.applyParticles(RoomParticles.byId(packet.particles()));
        }
    }
}
