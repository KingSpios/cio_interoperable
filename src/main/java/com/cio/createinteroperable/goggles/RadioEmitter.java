package com.cio.createinteroperable.goggles;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.joml.Vector3f;

/**
 * One antenna radiating rings for Radio Goggles: the block it is known by ({@code pos}: a mast's
 * bottom section, a dish's cabled cell), where its rings start relative to that block's centre
 * ({@code offset}: the middle of a stacked mast, the face of a dish), which way they travel, how
 * big they are ({@code size} blocks square, 1&ndash;3), a phase, so antennas don't all pulse in
 * step, and whether it is an antenna <b>receiving</b> (grey rings closing in on it, slower)
 * rather than transmitting.
 */
public record RadioEmitter(BlockPos pos, Vector3f offset, Direction facing, int size, int phase, boolean receiving) {

    public static final StreamCodec<ByteBuf, RadioEmitter> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadioEmitter::pos,
            ByteBufCodecs.VECTOR3F, RadioEmitter::offset,
            Direction.STREAM_CODEC, RadioEmitter::facing,
            ByteBufCodecs.VAR_INT, RadioEmitter::size,
            ByteBufCodecs.VAR_INT, RadioEmitter::phase,
            ByteBufCodecs.BOOL, RadioEmitter::receiving,
            RadioEmitter::new);
}
