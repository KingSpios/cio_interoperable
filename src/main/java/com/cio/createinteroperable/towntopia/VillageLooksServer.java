package com.cio.createinteroperable.towntopia;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.mayor.MayorTownHallLink;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerVillageLink;
import com.alex.test.village.claims.VillageClaim;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server side of the per-village villager look: which village a villager belongs to, and who may change a village's look
 * (an operator, the claim owner, or anyone when the village has no owner). Needs TownTopia; reached from the entity
 * mixin, which installs the packet handler.
 */
public final class VillageLooksServer {
    private static final int MAX_LINES = 512;
    private static final int MAX_LINE = 80;
    private static final double REACH_SQR = 64.0;

    private VillageLooksServer() {
    }

    /** Hooks the client-to-server packet up. Safe to call again. */
    public static void install() {
        SetVillageLookPacket.HANDLER = VillageLooksServer::handle;
    }

    /** The village a villager belongs to (a mayor through its town hall link), or null. */
    public static UUID villageIdOf(NpcEntity npc) {
        VillagerVillageLink link = npc.getVillageLink();
        if (link != null) {
            return link.villageId();
        }
        if (npc instanceof MayorEntity mayor) {
            MayorTownHallLink hall = mayor.getTownHallLink();
            if (hall != null) {
                return hall.villageId();
            }
        }
        return null;
    }

    private static void handle(ServerPlayer player, SetVillageLookPacket packet) {
        if (!TowntopiaDoors.active()) {
            return;
        }
        Entity found = player.level().getEntity(packet.mayorId());
        if (!(found instanceof MayorEntity mayor) || player.distanceToSqr(mayor) > REACH_SQR) {
            return;
        }
        UUID id = villageIdOf(mayor);
        VillageManager village = id == null ? null : VillageManagerRegistry.get(player.server).get(id);
        if (village == null) {
            return;
        }
        VillageLooks store = VillageLooks.get(player.server);
        VillageClaim claim = village.claim();
        boolean allowed = player.hasPermissions(2) || !claim.hasOwner() || claim.isOwner(player.getUUID());
        String theme = VillageLook.name(packet.theme());
        if (!allowed || !VillageLook.validTheme(theme)) {
            // Put the player's screen back to what is really stored.
            VillageLook now = store.look(id);
            PacketDistributor.sendToPlayer(player, new VillageLooksPacket(false, List.of(entry(id, now))));
            return;
        }
        List<String> lines = new ArrayList<>();
        for (String line : packet.changes()) {
            if (lines.size() < MAX_LINES && line.length() <= MAX_LINE && line.indexOf(':') > 0 && line.indexOf('=') > 0) {
                lines.add(line);
            }
        }
        VillageLook look = new VillageLook(theme, lines);
        store.set(id, look);
        PacketDistributor.sendToAllPlayers(new VillageLooksPacket(false, List.of(entry(id, look))));
    }

    private static VillageLooksPacket.Entry entry(UUID id, VillageLook look) {
        return look == null
                ? new VillageLooksPacket.Entry(id, "", List.of())
                : new VillageLooksPacket.Entry(id, look.theme(), look.changes());
    }

    /** True when the connection's villager has a village id to send (for the entity mixin). */
    public static String idText(NpcEntity npc) {
        UUID id = villageIdOf(npc);
        return id == null ? "" : id.toString();
    }
}
