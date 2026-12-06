package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client &rarr; server: the Thermostat panel's MAP tab is open; send its floor plan ({@link ThermostatMapPacket}). */
public record ThermostatMapRequestPacket(BlockPos pos) implements CustomPacketPayload {
    public static final Type<ThermostatMapRequestPacket> TYPE = new Type<>(CreateInteroperable.rl("thermostat_map_request"));

    public static final StreamCodec<ByteBuf, ThermostatMapRequestPacket> STREAM_CODEC =
            BlockPos.STREAM_CODEC.map(ThermostatMapRequestPacket::new, ThermostatMapRequestPacket::pos);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThermostatMapRequestPacket packet, IPayloadContext context) {
        sendMap(context, packet.pos(), "");
    }

    /** Builds the floor plan of the thermostat at {@code pos} and sends it to the asking player, with {@code notice}. */
    static void sendMap(IPayloadContext context, BlockPos pos, String notice) {
        if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!level.isLoaded(pos) || !player.canInteractWithBlock(pos, 20)) {
            return;
        }
        if (level.getBlockEntity(pos) instanceof ThermostatBlockEntity thermostat) {
            ThermostatMapPacket map = ThermostatZones.buildMap(level, thermostat, notice);
            if (map != null) {
                PacketDistributor.sendToPlayer(player, map);
            }
        }
    }
}
