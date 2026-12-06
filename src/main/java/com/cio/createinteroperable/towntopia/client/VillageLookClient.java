package com.cio.createinteroperable.towntopia.client;

import com.alex.test.ClientConfig;
import com.alex.test.client.VillagerTheme;
import com.alex.test.entity.NpcEntity;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.cio.createinteroperable.towntopia.SetVillageLookPacket;
import com.cio.createinteroperable.towntopia.VillageLook;
import com.cio.createinteroperable.towntopia.VillageLookData;
import com.cio.createinteroperable.towntopia.VillageLooks;

/**
 * Client side of the per-village villager look.
 *
 * <p>Drawing: while a villager is drawn ({@link #enter}) its village's look, if the village has one, decides the skin
 * set and the skin changes; a villager without a look (no village, or a village nobody has set) is drawn with the
 * player's own client setting, as TownTopia does.</p>
 *
 * <p>Mayor screen: while it is open ({@link #beginScreen}) TownTopia's own theme tab edits the look of the mayor's
 * village instead of the client config. TownTopia's global state is simply refreshed from the village's look for
 * that time, and the four config calls the tab uses are redirected here; closing the screen refreshes it back.</p>
 */
public final class VillageLookClient {
    private static final Object NONE = new Object();
    private static final ArrayDeque<Object> STACK = new ArrayDeque<>();
    private static VillageLook entityLook;
    private static String skinKey;
    private static String screenVillage;
    private static int screenMayor;

    private VillageLookClient() {
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    /** Starts drawing a villager; pair with {@link #exit} when this returns true. */
    public static boolean enter(NpcEntity npc) {
        if (!TowntopiaDoors.active()) {
            return false;
        }
        STACK.push(entityLook == null ? NONE : entityLook);
        entityLook = VillageLooks.CLIENT.get(VillageLookData.villageOf(npc));
        return true;
    }

    public static void exit() {
        Object previous = STACK.pop();
        entityLook = previous == NONE ? null : (VillageLook) previous;
    }

    /** The look of the villager being drawn, or null for the player's own setting. */
    public static VillageLook entityLook() {
        return entityLook;
    }

    /** The skin whose picture is being chosen (set around {@code Skin.get}), or null. */
    public static String skinKey() {
        return skinKey;
    }

    public static String swapSkinKey(String key) {
        String previous = skinKey;
        skinKey = key;
        return previous;
    }

    /** The set a look dresses villagers in, honouring its change for {@link #skinKey()}. */
    public static VillagerTheme effective(VillageLook look) {
        VillagerTheme set = theme(look.theme());
        if (set == null) {
            return null;
        }
        String key = skinKey;
        String from = key == null ? null : look.changeFor(look.theme(), key);
        VillagerTheme changed = from == null ? null : theme(from);
        return changed != null ? changed : set;
    }

    private static VillagerTheme theme(String name) {
        return switch (VillageLook.name(name)) {
            case "classic" -> VillagerTheme.CLASSIC;
            case "london" -> VillagerTheme.LONDON;
            case "modern" -> VillagerTheme.MODERN;
            case "rustic" -> VillagerTheme.RUSTIC;
            default -> null;
        };
    }

    // ---- the mayor screen ----------------------------------------------------------------------------------------

    public static void beginScreen(int mayorId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !TowntopiaDoors.active()) {
            return;
        }
        String village = mc.level.getEntity(mayorId) instanceof Entity e ? VillageLookData.villageOf(e) : "";
        if (village.isEmpty()) {
            return;
        }
        boolean same = village.equals(screenVillage);
        screenVillage = village;
        screenMayor = mayorId;
        VillageLooks.onClientChange = VillageLookClient::onSync;
        if (!same) {
            VillagerTheme.refresh();
        }
    }

    public static void endScreen() {
        if (screenVillage != null) {
            screenVillage = null;
            VillagerTheme.refresh();
        }
    }

    private static void onSync() {
        if (screenVillage != null) {
            VillagerTheme.refresh();
        }
    }

    private static VillageLook screenLook() {
        return screenVillage == null ? null : VillageLooks.CLIENT.get(screenVillage);
    }

    /** The open village's set, or null to use the client config's. */
    public static VillagerTheme screenTheme() {
        VillageLook look = screenLook();
        return look == null ? null : theme(look.theme());
    }

    /** The open village's skin changes, or null to use the client config's. */
    public static List<String> screenChanges() {
        VillageLook look = screenLook();
        return look == null ? null : look.changes();
    }

    public static boolean editTheme(VillagerTheme set) {
        if (screenVillage == null) {
            return false;
        }
        commit(set, lines());
        return true;
    }

    public static boolean editChange(VillagerTheme inUse, String skin, VillagerTheme from) {
        if (screenVillage == null) {
            return false;
        }
        commit(set(), VillagerTheme.withChange(lines(), inUse, skin, from));
        return true;
    }

    public static boolean clearChanges(VillagerTheme inUse) {
        if (screenVillage == null) {
            return false;
        }
        commit(set(), VillagerTheme.withoutChanges(lines(), inUse));
        return true;
    }

    private static VillagerTheme set() {
        VillagerTheme t = screenTheme();
        return t != null ? t : ClientConfig.villagerTheme();
    }

    private static List<String> lines() {
        List<String> own = screenChanges();
        return own != null ? own : new ArrayList<>(ClientConfig.skinChanges());
    }

    private static void commit(VillagerTheme set, List<String> lines) {
        String name = set.name().toLowerCase(Locale.ROOT);
        VillageLooks.CLIENT.put(screenVillage, new VillageLook(name, lines));
        PacketDistributor.sendToServer(new SetVillageLookPacket(screenMayor, name, List.copyOf(lines)));
        VillagerTheme.refresh();
    }
}
