package com.cio.createinteroperable.grid;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Tells each joining player the server's Grid Standard ({@link GridStandardCheckPacket}). */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class GridStandardEvents {
    private GridStandardEvents() {
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new GridStandardCheckPacket(GridStandard.current().name()));
        }
    }
}
