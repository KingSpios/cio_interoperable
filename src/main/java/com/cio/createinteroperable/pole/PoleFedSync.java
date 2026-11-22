package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Tells every player in a dimension which devices a Utility Pole is feeding ({@link PoleFedPacket}), every 10 ticks. */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class PoleFedSync {
    private PoleFedSync() {
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 10 != 0 || level.players().isEmpty()) {
            return;
        }
        List<PoleFedPacket.Entry> entries = new ArrayList<>();
        for (Map.Entry<BlockPos, Double> fed : PoleLighting.fedDevices(level).entrySet()) {
            if (entries.size() >= PoleFedPacket.MAX) {
                break;
            }
            entries.add(new PoleFedPacket.Entry(fed.getKey(), fed.getValue().floatValue()));
        }
        PoleFedPacket packet = new PoleFedPacket(entries);
        for (ServerPlayer player : level.players()) {
            PacketDistributor.sendToPlayer(player, packet);
        }
    }
}
