package com.cio.createinteroperable.letterino;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: the whole settings of a Letterino panel, from its screen, and the panel length
 * wanted while it is locked (ignored while it is free). With {@code mount} &ge; 0 it instead turns the
 * chain's reading order round to that {@link Letterino.Mount} (column bottom-up / top-down,
 * hanging upright / upside down) and the settings are not applied.
 */
public record LetterinoEditPacket(BlockPos pos, LetterinoSettings settings, int length, int mount) implements CustomPacketPayload {
    public static final Type<LetterinoEditPacket> TYPE = new Type<>(CreateInteroperable.rl("letterino_edit"));

    public static final StreamCodec<ByteBuf, LetterinoEditPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, LetterinoEditPacket::pos,
            LetterinoSettings.STREAM_CODEC, LetterinoEditPacket::settings,
            ByteBufCodecs.VAR_INT, LetterinoEditPacket::length,
            ByteBufCodecs.VAR_INT, LetterinoEditPacket::mount,
            LetterinoEditPacket::new);

    public LetterinoEditPacket(BlockPos pos, LetterinoSettings settings, int length) {
        this(pos, settings, length, -1);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LetterinoEditPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 4)
                || !(player.level().getBlockEntity(packet.pos()) instanceof LetterinoBlockEntity sign)) {
            return;
        }
        Letterino.Mount[] mounts = Letterino.Mount.values();
        if (packet.mount() >= 0) {
            if (packet.mount() < mounts.length) {
                sign.applyMount(mounts[packet.mount()]);
            }
            return;
        }
        sign.applySettings(packet.settings().copy().clamp(), Math.max(1, Math.min(Letterino.MAX_CHAIN, packet.length())));
    }
}
