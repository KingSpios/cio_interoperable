package com.cio.createinteroperable.towntopia;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;

/**
 * The synced entity-data field that tells clients which village a villager belongs to (the village id as text, empty
 * for none). The accessor is created by {@code TowntopiaNpcLookDataMixin} while TownTopia's villager class initialises.
 */
public final class VillageLookData {
    public static volatile EntityDataAccessor<String> VILLAGE;

    private VillageLookData() {
    }

    /** The village id text of a villager, or "" when unknown. */
    public static String villageOf(Entity npc) {
        EntityDataAccessor<String> accessor = VILLAGE;
        return accessor == null ? "" : npc.getEntityData().get(accessor);
    }
}
