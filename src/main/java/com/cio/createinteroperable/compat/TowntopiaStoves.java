package com.cio.createinteroperable.compat;

import com.mrcrayfish.furniture.refurbished.blockentity.StoveBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Lets a TownTopia cook use a Refurbished Furniture stove as a heat source (special integration, see
 * {@link TowntopiaDoors#active()}). The stove is matched by block id; the Refurbished classes are only touched
 * after an id matched, which implies the mod is present.
 *
 * <p>TownTopia's kitchen scan only knows vanilla furnaces, smokers and campfires. A stove whose {@code POWERED}
 * state is set (the electricity network reaches it) counts as a furnace there. While the cook works the stove's
 * own switch is turned on (so it draws its load and glows), and off again afterwards.
 */
public final class TowntopiaStoves {
    private TowntopiaStoves() {
    }

    /** A Refurbished stove (light / dark). */
    public static boolean isStove(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return "refurbished_furniture".equals(id.getNamespace()) && id.getPath().endsWith("stove");
    }

    /** Gate + id check, for the cook's light/extinguish step (powered or not). */
    public static boolean isStoveActive(BlockState state) {
        return TowntopiaDoors.active() && isStove(state);
    }

    /** A stove that is wired to a live network right now; the cook only counts these as a heat source. */
    public static boolean isPoweredStove(BlockState state) {
        return TowntopiaDoors.active() && isStove(state)
            && state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED);
    }

    /** Flips the stove's own switch (the cook lighting / putting out its burner). */
    public static void setSwitch(ServerLevel level, BlockPos pos, boolean on) {
        if (level.getBlockEntity(pos) instanceof StoveBlockEntity stove && stove.isDeviceEnabled() != on) {
            stove.setDeviceState(on);
            // The block state's LIT follows POWERED && enabled; setDeviceState only syncs the entity.
            BlockState state = level.getBlockState(pos);
            if (state.hasProperty(BlockStateProperties.LIT)) {
                level.setBlock(pos, state.setValue(BlockStateProperties.LIT, on && stove.isNodePowered()), 3);
            }
        }
    }
}
