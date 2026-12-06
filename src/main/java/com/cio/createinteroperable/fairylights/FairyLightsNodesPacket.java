package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * Server to client: the ids of every Electro Energetics detached node that is a Fairy Lights string
 * end (the whole list each time; it is short). The client hides them unless an Electro Energetics
 * wire spool is in hand ({@link #isStringEnd}). Holds no Electro Energetics type, so it can be
 * registered with the rest of CIO's packets.
 */
public record FairyLightsNodesPacket(List<Integer> ids) implements CustomPacketPayload {
    public static final int MAX = 65536;
    public static final Type<FairyLightsNodesPacket> TYPE = new Type<>(CreateInteroperable.rl("fairy_lights_nodes"));
    public static final StreamCodec<ByteBuf, FairyLightsNodesPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX)), FairyLightsNodesPacket::ids,
            FairyLightsNodesPacket::new);

    /** Client: the detached node ids that are string ends. */
    private static volatile IntSet clientIds = new IntOpenHashSet();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FairyLightsNodesPacket packet, IPayloadContext context) {
        clientIds = new IntOpenHashSet(packet.ids());
    }

    /** Client: whether detached node {@code id} is a Fairy Lights string end. */
    public static boolean isStringEnd(int id) {
        return clientIds.contains(id);
    }
}
