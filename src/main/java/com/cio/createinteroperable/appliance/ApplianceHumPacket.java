package com.cio.createinteroperable.appliance;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import com.cio.createinteroperable.appliance.client.ApplianceHumClient;

/**
 * Server &rarr; client, every {@link Appliances#INTERVAL} ticks: the fridges and freezers near
 * the player that are working right now, i.e. running and with something in them they are
 * turning into something else ({@link ApplianceTransforms#advance}). Only these hum
 * ({@link ApplianceHumClient}); the client can't tell on its own, since a fridge's contents
 * are never synced to it. An empty list ends the hum.
 */
public record ApplianceHumPacket(List<BlockPos> working) implements CustomPacketPayload {

    public static final Type<ApplianceHumPacket> TYPE = new Type<>(CreateInteroperable.rl("appliance_hum"));

    public static final StreamCodec<ByteBuf, ApplianceHumPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(64)), ApplianceHumPacket::working,
            ApplianceHumPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ApplianceHumPacket packet, IPayloadContext context) {
        ApplianceHumClient.setWorking(packet.working());
    }
}
