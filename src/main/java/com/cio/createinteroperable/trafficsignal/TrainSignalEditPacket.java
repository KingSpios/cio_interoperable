package com.cio.createinteroperable.trafficsignal;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client &rarr; server: one edit from the Train Signal screen. */
public record TrainSignalEditPacket(BlockPos pos, int op, int index, int value, String text) implements CustomPacketPayload {
    /** text = the new name. */
    public static final int NAME = 0;
    /** value = strength 0-15. */
    public static final int MIN = 1;
    public static final int MAX = 2;
    /** value = lamp * 3 + mode ordinal. */
    public static final int LAMP = 3;
    /** value = lens * 16 + index of the lens's colour / display. */
    public static final int COLOUR = 4;
    public static final int ADD = 5;
    public static final int DUPLICATE = 6;
    public static final int REMOVE = 7;
    public static final int MOVE_UP = 8;
    public static final int MOVE_DOWN = 9;
    /** value = Source ordinal. */
    public static final int SOURCE = 10;
    /** value = blocks 1-15. */
    public static final int RANGE = 11;
    /** Manual mode, showing aspect {@code index}. */
    public static final int SHOW = 12;
    /** A TPS-paired signal's averaging window: value = seconds (snapped to {@link ServerTps#WINDOWS}). */
    public static final int TPS_WINDOW = 13;

    public static final Type<TrainSignalEditPacket> TYPE = new Type<>(CreateInteroperable.rl("train_signal_edit"));

    public static final StreamCodec<ByteBuf, TrainSignalEditPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TrainSignalEditPacket::pos,
            ByteBufCodecs.VAR_INT, TrainSignalEditPacket::op,
            ByteBufCodecs.VAR_INT, TrainSignalEditPacket::index,
            ByteBufCodecs.VAR_INT, TrainSignalEditPacket::value,
            ByteBufCodecs.stringUtf8(64), TrainSignalEditPacket::text,
            TrainSignalEditPacket::new);

    public static TrainSignalEditPacket of(BlockPos pos, int op, int index, int value) {
        return new TrainSignalEditPacket(pos, op, index, value, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TrainSignalEditPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 4)
                || !(player.level().getBlockEntity(packet.pos()) instanceof TrainSignalBlockEntity signal)) {
            return;
        }
        signal.edit(packet.op(), packet.index(), packet.value(), packet.text());
    }
}
