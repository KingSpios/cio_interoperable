package com.cio.createinteroperable.pole;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;

/**
 * What every Utility Pole block entity holds, whichever grid it is wired for:
 * the {@link UtilityPoleLayout} of its fittings, its {@link #signs()} and the
 * {@link #wood()} it wears. The CEE pole's is a plain {@link UtilityPoleBlockEntity}; the CPG
 * pole's has to be a Power Grid block entity, so the two share this instead
 * of a base class. The model and the wire attach points read these; only the
 * server writes them.
 */
public interface UtilityPoleFittings {
    UtilityPoleLayout layout();

    /** Stores and syncs a new layout (server). */
    void setLayout(UtilityPoleLayout layout);

    /** The street signs hung on its sides. */
    UtilityPoleSigns signs();

    /** Stores and syncs new street signs (server). */
    void setSigns(UtilityPoleSigns signs);

    /** The log whose bark the pole's wooden parts wear, or null for the pole's own oak texture. */
    @Nullable
    Block wood();

    /** Stores and syncs a new wood (server). */
    void setWood(@Nullable Block wood);

    static void save(CompoundTag tag, UtilityPoleLayout layout, UtilityPoleSigns signs, @Nullable Block wood) {
        tag.put("Layout", layout.save());
        if (!signs.isEmpty()) {
            tag.put("StreetSigns", signs.save());
        }
        if (wood != null) {
            tag.putString("Wood", BuiltInRegistries.BLOCK.getKey(wood).toString());
        }
    }

    static UtilityPoleLayout loadLayout(CompoundTag tag) {
        return UtilityPoleLayout.load(tag.getCompound("Layout"));
    }

    static UtilityPoleSigns loadSigns(CompoundTag tag) {
        return tag.contains("StreetSigns") ? UtilityPoleSigns.load(tag.getCompound("StreetSigns")) : UtilityPoleSigns.EMPTY;
    }

    @Nullable
    static Block loadWood(CompoundTag tag) {
        ResourceLocation id = tag.contains("Wood") ? ResourceLocation.tryParse(tag.getString("Wood")) : null;
        return id != null && BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.get(id) : null;
    }
}
