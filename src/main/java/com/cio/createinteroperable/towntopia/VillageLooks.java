package com.cio.createinteroperable.towntopia;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The villager look of every village that has been given one, saved with the world. A village without an entry keeps
 * following each player's own client skin setting (TownTopia's behaviour). Vanilla types only.
 */
public final class VillageLooks extends SavedData {
    private static final String NAME = "cio_tt_village_looks";

    /** Client side: village id (text) to look, as last sent by the server. */
    public static final Map<String, VillageLook> CLIENT = new ConcurrentHashMap<>();
    /** Client side: run after the server sent new looks (set by the mayor screen glue). */
    public static volatile Runnable onClientChange;

    private final Map<UUID, VillageLook> looks = new HashMap<>();

    public static VillageLooks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(VillageLooks::new, VillageLooks::load, null), NAME);
    }

    public VillageLook look(UUID village) {
        return this.looks.get(village);
    }

    public void set(UUID village, VillageLook look) {
        this.looks.put(village, look);
        this.setDirty();
    }

    public Map<UUID, VillageLook> all() {
        return Map.copyOf(this.looks);
    }

    private static VillageLooks load(CompoundTag tag, HolderLookup.Provider registries) {
        VillageLooks out = new VillageLooks();
        for (Tag raw : tag.getList("looks", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            List<String> lines = new ArrayList<>();
            for (Tag line : t.getList("changes", Tag.TAG_STRING)) {
                lines.add(line.getAsString());
            }
            out.looks.put(t.getUUID("id"), new VillageLook(t.getString("theme"), lines));
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        this.looks.forEach((id, look) -> {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("theme", look.theme());
            ListTag lines = new ListTag();
            for (String line : look.changes()) {
                lines.add(StringTag.valueOf(line));
            }
            t.put("changes", lines);
            list.add(t);
        });
        tag.put("looks", list);
        return tag;
    }
}
