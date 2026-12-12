package com.cio.createinteroperable.cooking;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;
import java.util.Set;

/**
 * "Is this block a heat source a Refurbished frying pan may cook on?" without touching any
 * optional mod's classes.
 *
 * <ul>
 *     <li><b>Let's Do stoves:</b> a block of a Let's Do mod in one of Let's Do's own
 *     {@code allows_cooking} tags (Let's Do's whole heat test, javap on Farm &amp; Charm, Candlelight,
 *     Bakery, Meadow, Herbal Brews).</li>
 *     <li><b>Campfires</b> ({@code #minecraft:campfires}), the <b>magma block</b>, and
 *     <b>Farmer's Delight's stove</b> ({@code farmersdelight:stove}): the shared extras of those
 *     tags and Farmer's Delight's {@code heat_sources} (user, 2026-11-25).</li>
 *     <li>Deliberately <b>not</b> the redstone block (user, 2026-11-25), lava, fire or a lava cauldron.</li>
 * </ul>
 * A block with a {@code lit} state (campfires, the Let's Do and Farmer's Delight stoves) must be
 * lit, as in Let's Do and Farmer's Delight; one without counts as hot.
 */
public final class CookingHeat {
    private CookingHeat() {}

    private static final List<TagKey<Block>> LETS_DO_TAGS = List.of(
            tag("farm_and_charm", "allows_cooking"),
            tag("candlelight", "allows_cooking"),
            tag("bakery", "allows_cooking"),
            tag("meadow", "allows_cooking"),
            tag("herbalbrews", "allows_cooking"),
            tag("c", "allows_cooking"));

    /** Let's Do mod ids (satisfy's series). */
    private static final Set<String> LETS_DO = Set.of(
            "farm_and_charm", "candlelight", "bakery", "meadow", "herbalbrews", "vinery",
            "brewery", "beachparty", "bloomingnature", "wildernature", "hearth_and_timber",
            "alpinewhispers", "furniture", "lilis_lucky_lures", "lilis_pottery", "nethervinery");

    private static final ResourceLocation FARMERS_DELIGHT_STOVE = ResourceLocation.fromNamespaceAndPath("farmersdelight", "stove");

    private static TagKey<Block> tag(String namespace, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    /** True if a Refurbished frying pan standing on {@code state} cooks. */
    public static boolean isHeatSource(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)) {
            return false;
        }
        if (state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id.equals(FARMERS_DELIGHT_STOVE)) {
            return true;
        }
        if (!LETS_DO.contains(id.getNamespace())) {
            return false;
        }
        for (TagKey<Block> tag : LETS_DO_TAGS) {
            if (state.is(tag)) {
                return true;
            }
        }
        return false;
    }

    /** True for any of Let's Do's {@code allows_cooking} tags (any namespace, path {@code allows_cooking}). */
    public static boolean isCookingTag(TagKey<Block> tag) {
        return tag != null && "allows_cooking".equals(tag.location().getPath());
    }
}
