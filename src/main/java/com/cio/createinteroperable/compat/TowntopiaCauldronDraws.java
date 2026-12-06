package com.cio.createinteroperable.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * The millibuckets villagers have already drawn from each vanilla water cauldron, saved with the world. A cauldron level
 * is 333 mB and cannot hold part of a level, so a drink of 250 mB is remembered here until a whole level has been used.
 * Each entry also keeps the level the cauldron had when it was written: if the cauldron has a different level when it is
 * read (a player filled or emptied it), the entry no longer applies and counts as zero.
 */
public final class TowntopiaCauldronDraws extends SavedData {
    private static final String NAME = "cio_tt_cauldron_draws";

    private record Entry(int level, int mb) {
    }

    private final Map<BlockPos, Entry> entries = new HashMap<>();

    public static TowntopiaCauldronDraws of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(TowntopiaCauldronDraws::new, TowntopiaCauldronDraws::load, null), NAME);
    }

    /** The mB already drawn from the cauldron at {@code pos}, which now has {@code levels} levels. */
    public int drawn(BlockPos pos, int levels) {
        Entry e = this.entries.get(pos);
        return e != null && e.level == levels ? e.mb : 0;
    }

    /** Remembers {@code mb} drawn with the cauldron left at {@code levels}; 0 forgets it. */
    public void set(BlockPos pos, int levels, int mb) {
        if (mb <= 0) {
            this.forget(pos);
        } else {
            this.entries.put(pos.immutable(), new Entry(levels, mb));
            this.setDirty();
        }
    }

    public void forget(BlockPos pos) {
        if (this.entries.remove(pos) != null) {
            this.setDirty();
        }
    }

    private static TowntopiaCauldronDraws load(CompoundTag tag, HolderLookup.Provider registries) {
        TowntopiaCauldronDraws draws = new TowntopiaCauldronDraws();
        for (Tag raw : tag.getList("draws", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            draws.entries.put(BlockPos.of(t.getLong("pos")), new Entry(t.getInt("level"), t.getInt("mb")));
        }
        return draws;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        this.entries.forEach((pos, e) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("pos", pos.asLong());
            t.putInt("level", e.level);
            t.putInt("mb", e.mb);
            list.add(t);
        });
        tag.put("draws", list);
        return tag;
    }
}
