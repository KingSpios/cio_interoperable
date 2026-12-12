package com.cio.createinteroperable.generation;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server &rarr; client: the server's Generator Balance in force this session, and what it will be after its next
 * restart, so the client computes alternator stress the server's way and the manual shows both. Sent on login and after
 * an operator changes it.
 */
public record GeneratorBalanceSyncPacket(GeneratorBalance.Mode inForce, GeneratorBalance.Mode pending)
        implements CustomPacketPayload {
    public static final Type<GeneratorBalanceSyncPacket> TYPE = new Type<>(CreateInteroperable.rl("generator_balance_sync"));
    public static final StreamCodec<ByteBuf, GeneratorBalanceSyncPacket> STREAM_CODEC = StreamCodec.composite(
            GeneratorBalanceSetPacket.MODE_CODEC, GeneratorBalanceSyncPacket::inForce,
            GeneratorBalanceSetPacket.MODE_CODEC, GeneratorBalanceSyncPacket::pending,
            GeneratorBalanceSyncPacket::new);

    /** The server's current state. */
    static GeneratorBalanceSyncPacket now() {
        return new GeneratorBalanceSyncPacket(GeneratorBalance.active(), GeneratorBalance.configured());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GeneratorBalanceSyncPacket packet, IPayloadContext context) {
        GeneratorBalance.setSynced(packet.inForce(), packet.pending());
    }
}
