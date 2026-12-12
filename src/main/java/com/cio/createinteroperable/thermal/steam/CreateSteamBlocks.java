package com.cio.createinteroperable.thermal.steam;

import com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Create blocks the pipe-fed Steam Engine needs, looked up by id: Create's
 * {@code AllBlocks} entries are Registrate types, which CIO doesn't compile
 * against (Create is pulled in {@code transitive = false}). The pipes an engine
 * mounts on are {@link com.cio.createinteroperable.pipe.PipeKind}s.
 */
public final class CreateSteamBlocks {
    private static final ResourceLocation COPPER_CASING = ResourceLocation.fromNamespaceAndPath("create", "copper_casing");

    private CreateSteamBlocks() {
    }

    public static Block copperCasing() {
        return BuiltInRegistries.BLOCK.get(COPPER_CASING);
    }

    public static boolean isSteamEngine(BlockState state) {
        return state.getBlock() instanceof SteamEngineBlock;
    }

    public static boolean isSteamEngine(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof SteamEngineBlock;
    }
}
