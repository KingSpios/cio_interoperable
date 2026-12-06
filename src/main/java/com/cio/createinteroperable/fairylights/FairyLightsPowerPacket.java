package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: which Fairy Lights strings have power ({@link FairyLightsPower}). {@code full}
 * replaces everything the client knew (on joining a level); otherwise only the listed strings change.
 */
public record FairyLightsPowerPacket(List<Entry> entries, boolean full) implements CustomPacketPayload {
    public static final int MAX = 1024;

    public FairyLightsPowerPacket(List<Entry> entries) {
        this(entries, false);
    }

    public record Entry(UUID id, boolean powered) {
        public static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Entry::id,
                ByteBufCodecs.BOOL, Entry::powered,
                Entry::new);
    }

    public static final Type<FairyLightsPowerPacket> TYPE = new Type<>(CreateInteroperable.rl("fairy_lights_power"));
    public static final StreamCodec<ByteBuf, FairyLightsPowerPacket> STREAM_CODEC = StreamCodec.composite(
            Entry.CODEC.apply(ByteBufCodecs.list(MAX)), FairyLightsPowerPacket::entries,
            ByteBufCodecs.BOOL, FairyLightsPowerPacket::full,
            FairyLightsPowerPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FairyLightsPowerPacket packet, IPayloadContext context) {
        FairyLightsPower.accept(packet.entries(), packet.full());
    }
}
