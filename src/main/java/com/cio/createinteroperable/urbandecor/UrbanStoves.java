package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.mixin.BlockEntityTypeValidBlocksAccessor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Lets Urban Decor's stove (a plain decoration) carry its furnace block entity,
 * {@code urban_decor:furnace_decor} (see {@code UrbanStoveBlockMixin}): that type only
 * accepts the blocks Urban Decor registered it for, so the stove is added to them.
 *
 * <p>Not through {@link BlockEntityTypeAddBlocksEvent#modify}: it requires every added block
 * to extend the common superclass of the type's blocks ({@code MicrowaveBlock}), and the
 * stove is a plain {@code Block}, so it threw and failed mod loading (0.1.227). The set is
 * replaced directly instead, still during the event, as NeoForge's own accessor does; the
 * set only decides which states the block entity is valid for.</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID)
public final class UrbanStoves {
    private static final ResourceLocation FURNACE_DECOR = ResourceLocation.parse("urban_decor:furnace_decor");

    private UrbanStoves() {
    }

    /** Urban Decor's furnace block entity type, or null without Urban Decor. */
    @Nullable
    public static BlockEntityType<?> furnaceType() {
        return BuiltInRegistries.BLOCK_ENTITY_TYPE.get(FURNACE_DECOR);
    }

    @SubscribeEvent
    static void onAddBlocks(BlockEntityTypeAddBlocksEvent event) {
        BlockEntityType<?> type = furnaceType();
        Set<Block> stoves = UrbanFixtures.stoveBlocks();
        if (type == null || stoves.isEmpty() || type.getValidBlocks().containsAll(stoves)) {
            return;
        }
        Set<Block> blocks = new HashSet<>(type.getValidBlocks());
        blocks.addAll(stoves);
        ((BlockEntityTypeValidBlocksAccessor) type).cio$setValidBlocks(Set.copyOf(blocks));
    }
}
