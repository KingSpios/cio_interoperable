package com.cio.createinteroperable.generation;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Generator Balance lifecycle (game bus): the mode is fixed when a server starts (dedicated, or a single-player / LAN
 * world opening; restart-only by design), and a player who joins is told what it is and what the next start will use.
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class GeneratorBalanceEvents {
    private GeneratorBalanceEvents() {
    }

    @SubscribeEvent
    static void onServerStarting(ServerAboutToStartEvent event) {
        GeneratorBalance.activate();
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, GeneratorBalanceSyncPacket.now());
        }
    }
}
