package com.cio.createinteroperable.towntopia;

import com.cio.createinteroperable.CreateInteroperable;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server to client: a villager's thirst (0-100) for the open villager screen. TownTopia syncs the other gauges through
 * the menu; thirst is CIO's own value, so it is sent to the players looking at that villager, once a second, and the
 * screen reads it from {@link #VALUES} (see {@code TowntopiaVillagerMenuThirstMixin}).
 */
public record ThirstGaugePacket(int villagerId, int value) implements CustomPacketPayload {

    public static final Type<ThirstGaugePacket> TYPE = new Type<>(CreateInteroperable.rl("thirst_gauge"));

    public static final StreamCodec<ByteBuf, ThirstGaugePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ThirstGaugePacket::villagerId,
            ByteBufCodecs.VAR_INT, ThirstGaugePacket::value,
            ThirstGaugePacket::new);

    /** Client side: entity id to thirst, as last sent. */
    public static final Map<Integer, Integer> VALUES = new ConcurrentHashMap<>();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ThirstGaugePacket packet, IPayloadContext context) {
        VALUES.put(packet.villagerId(), packet.value());
    }
}
