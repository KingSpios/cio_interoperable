package com.cio.createinteroperable.thermal.climate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * The rooms' temperatures, kept with the world (one per level) so a reload doesn't reset every room to the outside
 * temperature. Each room is stored as its offset over the outside, under a few cells inside it (its devices' anchors,
 * a passive space's seed). When the world loads, the first room to form around one of those cells takes the offset
 * back ({@link RoomClimates}); entries no room has claimed yet are kept until one does.
 */
final class RoomClimateSave extends SavedData {
    static final String NAME = "createinteroperable_rooms";
    /** At most this many cells are kept. */
    static final int MAX_ENTRIES = 4096;

    /** Offset C by {@link BlockPos#asLong} of a cell in the room. */
    final Map<Long, Float> offsets = new HashMap<>();

    static Factory<RoomClimateSave> factory() {
        return new Factory<>(RoomClimateSave::new, RoomClimateSave::load, null);
    }

    private static RoomClimateSave load(CompoundTag tag, HolderLookup.Provider registries) {
        RoomClimateSave save = new RoomClimateSave();
        long[] cells = tag.getLongArray("Cells");
        int[] offsets = tag.getIntArray("Offsets");
        for (int i = 0; i < Math.min(cells.length, offsets.length) && i < MAX_ENTRIES; i++) {
            float offset = Float.intBitsToFloat(offsets[i]);
            if (Float.isFinite(offset)) {
                save.offsets.put(cells[i], offset);
            }
        }
        return save;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        long[] cells = new long[offsets.size()];
        int[] values = new int[offsets.size()];
        int i = 0;
        for (Map.Entry<Long, Float> entry : offsets.entrySet()) {
            cells[i] = entry.getKey();
            values[i] = Float.floatToIntBits(entry.getValue());
            i++;
        }
        tag.putLongArray("Cells", cells);
        tag.putIntArray("Offsets", values);
        return tag;
    }

    /** Replaces the stored rooms with {@code next}; marks the save dirty only when something changed. */
    void replace(Map<Long, Float> next) {
        if (!next.equals(offsets)) {
            offsets.clear();
            offsets.putAll(next);
            setDirty();
        }
    }

    static BlockPos cell(long key) {
        return BlockPos.of(key);
    }
}
