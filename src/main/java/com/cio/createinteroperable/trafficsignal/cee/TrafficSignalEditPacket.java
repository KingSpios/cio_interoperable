package com.cio.createinteroperable.trafficsignal.cee;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: one edit from the Traffic Signal screen. {@code origin} is the signal the
 * screen was opened on (the player must be able to reach it); {@code target} is the signal being
 * edited: the origin itself, or one of the signals linked to it over the data line.
 */
public record TrafficSignalEditPacket(BlockPos origin, BlockPos target, int op, int index, int value) implements CustomPacketPayload {
    /** value = lamp * 3 + mode ordinal. */
    public static final int LAMP = 0;
    /** value = seconds. */
    public static final int SECONDS = 1;
    public static final int ADD = 2;
    public static final int DUPLICATE = 3;
    public static final int REMOVE = 4;
    public static final int MOVE_UP = 5;
    public static final int MOVE_DOWN = 6;
    /** value 0/1: redstone / phase timer. */
    public static final int TIMER = 7;
    /** value 0/1. */
    public static final int AUXILIARY = 8;
    public static final int JUMP = 9;
    public static final int NEXT = 10;

    public static final Type<TrafficSignalEditPacket> TYPE = new Type<>(CreateInteroperable.rl("traffic_signal_edit"));

    public static final StreamCodec<ByteBuf, TrafficSignalEditPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TrafficSignalEditPacket::origin,
            BlockPos.STREAM_CODEC, TrafficSignalEditPacket::target,
            ByteBufCodecs.VAR_INT, TrafficSignalEditPacket::op,
            ByteBufCodecs.VAR_INT, TrafficSignalEditPacket::index,
            ByteBufCodecs.VAR_INT, TrafficSignalEditPacket::value,
            TrafficSignalEditPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TrafficSignalEditPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!level.isLoaded(packet.origin()) || !player.canInteractWithBlock(packet.origin(), 4)
                || !(level.getBlockEntity(packet.origin()) instanceof TrafficSignalBlockEntity origin)) {
            return;
        }
        TrafficSignalBlockEntity target = origin;
        if (!packet.target().equals(packet.origin())) {
            if (!origin.links().contains(packet.target()) || !level.isLoaded(packet.target())
                    || !(level.getBlockEntity(packet.target()) instanceof TrafficSignalBlockEntity linked)) {
                return;
            }
            target = linked;
        }
        target.edit(packet.op(), packet.index(), packet.value());
    }
}
