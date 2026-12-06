package com.cio.createinteroperable.fairylights;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** Server to client, every half second: every fed Fairy Lights string's readout ({@link FairyLightsReadouts}). */
public record FairyLightsReadoutPacket(List<FairyLightsReadouts.Readout> readouts) implements CustomPacketPayload {
    public static final int MAX = 4096;

    private static final StreamCodec<ByteBuf, FairyLightsReadouts.Readout> READOUT = new StreamCodec<>() {
        @Override
        public FairyLightsReadouts.Readout decode(ByteBuf buf) {
            BlockPos end1 = BlockPos.STREAM_CODEC.decode(buf), end2 = BlockPos.STREAM_CODEC.decode(buf);
            FairyLightsReadouts.Grid grid = FairyLightsReadouts.Grid.values()[buf.readByte() & 1];
            int wiring = buf.readByte();
            FairyLightsReadouts.Wiring w = FairyLightsReadouts.Wiring.values()[Math.floorMod(wiring, FairyLightsReadouts.Wiring.values().length)];
            return new FairyLightsReadouts.Readout(end1, end2, grid, w, buf.readFloat(), buf.readFloat(),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf));
        }

        @Override
        public void encode(ByteBuf buf, FairyLightsReadouts.Readout r) {
            BlockPos.STREAM_CODEC.encode(buf, r.end1());
            BlockPos.STREAM_CODEC.encode(buf, r.end2());
            buf.writeByte(r.grid().ordinal());
            buf.writeByte(r.wiring().ordinal());
            buf.writeFloat(r.volts());
            buf.writeFloat(r.rated());
            ByteBufCodecs.VAR_INT.encode(buf, r.lamps());
            ByteBufCodecs.VAR_INT.encode(buf, r.flames());
        }
    };

    public static final Type<FairyLightsReadoutPacket> TYPE = new Type<>(CreateInteroperable.rl("fairy_lights_readout"));
    public static final StreamCodec<ByteBuf, FairyLightsReadoutPacket> STREAM_CODEC = StreamCodec.composite(
            READOUT.apply(ByteBufCodecs.list(MAX)), FairyLightsReadoutPacket::readouts,
            FairyLightsReadoutPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FairyLightsReadoutPacket packet, IPayloadContext context) {
        FairyLightsReadouts.accept(packet.readouts());
    }
}
