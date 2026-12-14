package com.cio.createinteroperable.grid;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server &rarr; client on login: the server's Grid Standard. The Grid Standard is the one CIO setting that cannot be a
 * synced SERVER config (it is read while blocks register, before any world), so a client whose own
 * {@code createinteroperable-startup.toml} differs is told in chat. The server decides how devices behave either way;
 * the mismatch only makes the voltages the client shows (tooltips, labels) wrong.
 */
public record GridStandardCheckPacket(String standard) implements CustomPacketPayload {
    public static final Type<GridStandardCheckPacket> TYPE = new Type<>(CreateInteroperable.rl("grid_standard_check"));
    public static final StreamCodec<ByteBuf, GridStandardCheckPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, GridStandardCheckPacket::standard,
            GridStandardCheckPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GridStandardCheckPacket packet, IPayloadContext context) {
        String mine = GridStandard.current().name();
        if (!mine.equals(packet.standard())) {
            context.player().displayClientMessage(
                    Lang.component("grid_standard.mismatch", packet.standard(), mine).withStyle(ChatFormatting.RED), false);
        }
    }
}
