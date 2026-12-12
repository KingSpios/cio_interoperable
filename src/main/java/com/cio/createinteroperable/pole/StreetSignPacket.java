package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server: "the street sign on this side of that pole says this." Sent when the sign screen closes. */
public record StreetSignPacket(BlockPos pos, int side, String text) implements CustomPacketPayload {
    public static final Type<StreetSignPacket> TYPE = new Type<>(CreateInteroperable.rl("street_sign"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StreetSignPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StreetSignPacket::pos,
            ByteBufCodecs.VAR_INT, StreetSignPacket::side,
            ByteBufCodecs.stringUtf8(StreetSign.MAX_TEXT), StreetSignPacket::text,
            StreetSignPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(StreetSignPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator() || packet.side() < 0 || packet.side() > 3) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 4)) {
            return;
        }
        if (player.level().getBlockEntity(packet.pos()) instanceof UtilityPoleFittings pole) {
            Direction side = Direction.from2DDataValue(packet.side());
            StreetSign sign = pole.signs().at(side);
            if (sign != null) {
                pole.setSigns(pole.signs().with(side, sign.withText(packet.text())));
            }
        }
    }
}
