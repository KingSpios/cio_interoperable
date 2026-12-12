package com.cio.createinteroperable.towntopia;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Sends a joining player the looks of all villages. */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class VillageLooksEvents {
    private VillageLooksEvents() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Mods.TOWNTOPIA.present()) {
            return;
        }
        List<VillageLooksPacket.Entry> entries = new ArrayList<>();
        VillageLooks.get(player.server).all().forEach((id, look) ->
                entries.add(new VillageLooksPacket.Entry(id, look.theme(), look.changes())));
        PacketDistributor.sendToPlayer(player, new VillageLooksPacket(true, entries));
    }
}
