package com.cio.createinteroperable.telephone;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.cio.createinteroperable.telephone.client.TelephoneSoundClient;

/**
 * Server &rarr; client: a sound heard down a telephone line, coming out of the phone at
 * {@code phone}. See {@link TelephoneSoundRelay}.
 *
 * <p>{@link #ONCE} plays it and forgets it. The others drive a long-lived sound the client
 * keeps under ({@code phone}, {@code key}): {@link #START} (re)starts it {@code offsetTicks}
 * in (a jukebox song joined part-way), {@link #UPDATE} changes its volume and pitch (a
 * machine's loop speeding up), {@link #STOP} ends it.</p>
 *
 * <p>{@code filter}: {@link #FILTER_NONE}, {@link #FILTER_LINE} (a phone line), or
 * {@link #FILTER_POOR} (a radio a channel off: half the quality, see {@link PhoneLineFilter}).</p>
 */
public record TelephoneSoundPacket(int op, BlockPos phone, int key, ResourceLocation sound, SoundSource source,
                                   float volume, float pitch, long seed, int offsetTicks, boolean looping,
                                   int filter) implements CustomPacketPayload {

    public static final int ONCE = 0, START = 1, UPDATE = 2, STOP = 3;
    public static final int FILTER_NONE = 0, FILTER_LINE = 1, FILTER_POOR = 2;

    /** The filter for a sound heard at {@code quality} ({@link PhoneLineFilter#FULL} or less). */
    static int filterFor(float quality, boolean lineCompression) {
        return quality < PhoneLineFilter.FULL ? FILTER_POOR : lineCompression ? FILTER_LINE : FILTER_NONE;
    }

    /** The {@link PhoneLineFilter} quality for {@code filter}; 0 for none. */
    public static float qualityOf(int filter) {
        return switch (filter) {
            case FILTER_LINE -> PhoneLineFilter.FULL;
            case FILTER_POOR -> PhoneLineFilter.POOR;
            default -> 0f;
        };
    }

    public static final Type<TelephoneSoundPacket> TYPE = new Type<>(CreateInteroperable.rl("telephone_sound"));

    public static final StreamCodec<FriendlyByteBuf, TelephoneSoundPacket> STREAM_CODEC =
            StreamCodec.of(TelephoneSoundPacket::write, TelephoneSoundPacket::read);

    static TelephoneSoundPacket stop(BlockPos phone, int key) {
        return new TelephoneSoundPacket(STOP, phone, key, CreateInteroperable.rl("none"), SoundSource.MASTER,
                0f, 1f, 0L, 0, false, FILTER_NONE);
    }

    private static void write(FriendlyByteBuf buf, TelephoneSoundPacket p) {
        buf.writeByte(p.op);
        buf.writeBlockPos(p.phone);
        buf.writeInt(p.key);
        buf.writeResourceLocation(p.sound);
        buf.writeEnum(p.source);
        buf.writeFloat(p.volume);
        buf.writeFloat(p.pitch);
        buf.writeLong(p.seed);
        buf.writeVarInt(p.offsetTicks);
        buf.writeBoolean(p.looping);
        buf.writeByte(p.filter);
    }

    private static TelephoneSoundPacket read(FriendlyByteBuf buf) {
        return new TelephoneSoundPacket(buf.readByte(), buf.readBlockPos(), buf.readInt(), buf.readResourceLocation(),
                buf.readEnum(SoundSource.class), buf.readFloat(), buf.readFloat(), buf.readLong(), buf.readVarInt(),
                buf.readBoolean(), buf.readByte());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TelephoneSoundPacket packet, IPayloadContext context) {
        TelephoneSoundClient.handle(packet);
    }
}
