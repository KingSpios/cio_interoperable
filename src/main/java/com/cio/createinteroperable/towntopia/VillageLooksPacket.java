package com.cio.createinteroperable.towntopia;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/** Server to client: village looks. {@code replace} drops everything the client knew first (login). */
public record VillageLooksPacket(boolean replace, List<Entry> entries) implements CustomPacketPayload {

    /** An empty theme removes the village's look. */
    public record Entry(UUID village, String theme, List<String> changes) {
    }

    public static final Type<VillageLooksPacket> TYPE = new Type<>(CreateInteroperable.rl("village_looks"));

    private static final StreamCodec<ByteBuf, Entry> ENTRY = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Entry::village,
            ByteBufCodecs.STRING_UTF8, Entry::theme,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(512)), Entry::changes,
            Entry::new);

    public static final StreamCodec<ByteBuf, VillageLooksPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, VillageLooksPacket::replace,
            ENTRY.apply(ByteBufCodecs.list(4096)), VillageLooksPacket::entries,
            VillageLooksPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(VillageLooksPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (packet.replace()) {
                VillageLooks.CLIENT.clear();
            }
            for (Entry e : packet.entries()) {
                if (e.theme().isEmpty()) {
                    VillageLooks.CLIENT.remove(e.village().toString());
                } else {
                    VillageLooks.CLIENT.put(e.village().toString(), new VillageLook(e.theme(), e.changes()));
                }
            }
            Runnable after = VillageLooks.onClientChange;
            if (after != null) {
                after.run();
            }
        });
    }
}
