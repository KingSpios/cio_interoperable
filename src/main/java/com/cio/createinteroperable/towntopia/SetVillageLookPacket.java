package com.cio.createinteroperable.towntopia;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Client to server: set the look of the village of the mayor the player has open. The checks (who may, which village)
 * need TownTopia, so they live in {@link VillageLooksServer}, which installs itself in {@link #HANDLER}.
 */
public record SetVillageLookPacket(int mayorId, String theme, List<String> changes) implements CustomPacketPayload {

    public static final Type<SetVillageLookPacket> TYPE = new Type<>(CreateInteroperable.rl("set_village_look"));

    public static final StreamCodec<ByteBuf, SetVillageLookPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SetVillageLookPacket::mayorId,
            ByteBufCodecs.STRING_UTF8, SetVillageLookPacket::theme,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(512)), SetVillageLookPacket::changes,
            SetVillageLookPacket::new);

    /** Set once TownTopia's classes are loaded; null otherwise, and the packet is ignored. */
    public static volatile BiConsumer<ServerPlayer, SetVillageLookPacket> HANDLER;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SetVillageLookPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            BiConsumer<ServerPlayer, SetVillageLookPacket> handler = HANDLER;
            if (handler != null && context.player() instanceof ServerPlayer player) {
                handler.accept(player, packet);
            }
        });
    }
}
