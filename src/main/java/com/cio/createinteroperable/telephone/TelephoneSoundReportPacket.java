package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: a sound only this client played (machines, bells, engines: mods
 * play many of their sounds on the client alone, so the server never hears them) near the
 * phone at {@code phone}, which this client sees on an answered call. {@code gain} is how
 * loud it is at that phone. {@link #ONCE} for a one-off sound; a loop is reported with
 * {@link #KEEP} every half second while it plays, with how many ticks it has been playing
 * here ({@code elapsed}, -1 if unknown), and {@link #STOP} when it ends. The server checks
 * it all (see {@link TelephoneSoundRelay#onReport}).
 */
public record TelephoneSoundReportPacket(int op, BlockPos phone, ResourceLocation sound, SoundSource source,
                                         float gain, float pitch, Vec3 at, boolean looping, int elapsed)
        implements CustomPacketPayload {

    public static final int ONCE = 0, KEEP = 1, STOP = 2;

    public static final Type<TelephoneSoundReportPacket> TYPE = new Type<>(CreateInteroperable.rl("telephone_sound_report"));

    public static final StreamCodec<FriendlyByteBuf, TelephoneSoundReportPacket> STREAM_CODEC =
            StreamCodec.of(TelephoneSoundReportPacket::write, TelephoneSoundReportPacket::read);

    private static void write(FriendlyByteBuf buf, TelephoneSoundReportPacket p) {
        buf.writeByte(p.op);
        buf.writeBlockPos(p.phone);
        buf.writeResourceLocation(p.sound);
        buf.writeEnum(p.source);
        buf.writeFloat(p.gain);
        buf.writeFloat(p.pitch);
        buf.writeVec3(p.at);
        buf.writeBoolean(p.looping);
        buf.writeVarInt(p.elapsed);
    }

    private static TelephoneSoundReportPacket read(FriendlyByteBuf buf) {
        return new TelephoneSoundReportPacket(buf.readByte(), buf.readBlockPos(), buf.readResourceLocation(),
                buf.readEnum(SoundSource.class), buf.readFloat(), buf.readFloat(), buf.readVec3(), buf.readBoolean(),
                buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TelephoneSoundReportPacket packet, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            TelephoneSoundRelay.onReport(player, packet);
        }
    }
}
