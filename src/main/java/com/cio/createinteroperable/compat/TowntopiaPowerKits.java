package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds CIO Power Kits (both grids, every tier) in and around a TownTopia room, for its room schematic screens.
 * Those screens only draw the floor, the bottom wall row, doors and job furniture, so a kit never showed. Gated by
 * {@link TowntopiaDoors#active()} like the rest of the TownTopia hooks. Common types only (the callers are client
 * mixins).
 */
public final class TowntopiaPowerKits {

    /** Label drawn on the kit's box in the schematic (TownTopia uses single letters too: "D" door, "S" station). */
    public static final String LABEL = "P";
    /** Kits are wall-mounted: look this many blocks above each room tile. */
    private static final int HEIGHT = 4;

    private TowntopiaPowerKits() {
    }

    /** {@code deb_rectifier}, {@code deb_rectifier_tier1/3/4} and their {@code cee_} twins. */
    public static boolean isPowerKit(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!CreateInteroperable.ID.equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        if (path.startsWith("cee_")) {
            path = path.substring(4);
        }
        return path.equals("deb_rectifier") || path.startsWith("deb_rectifier_tier");
    }

    /**
     * Every Power Kit in the room's columns or the ring of wall cells around them, from each tile's own height up
     * to {@link #HEIGHT} above it. Empty unless the integration is active.
     */
    public static List<BlockPos> find(BlockGetter level, Collection<BlockPos> inside) {
        List<BlockPos> found = new ArrayList<>();
        if (level == null || inside == null || !TowntopiaDoors.active()) {
            return found;
        }
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos tile : inside) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy <= HEIGHT; dy++) {
                        BlockPos at = tile.offset(dx, dy, dz);
                        if (seen.add(at) && isPowerKit(level.getBlockState(at))) {
                            found.add(at);
                        }
                    }
                }
            }
        }
        return found;
    }
}
