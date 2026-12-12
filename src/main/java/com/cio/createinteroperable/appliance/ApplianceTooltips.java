package com.cio.createinteroperable.appliance;

import com.cio.createinteroperable.urbandecor.UrbanFixtures;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Which blocks CIO has given special functions to, by the id their sneak-look
 * tooltip is written under in the lang files ({@code appliance.<id>.title},
 * {@code .summary}, and {@code .needs} when the appliance needs power; see
 * {@code ApplianceTooltipClient}). One place for every addon, like the rest of
 * the universal appliance wrapper: Urban Decor's blocks are told apart by
 * {@link UrbanFixtures}, Refurbished Furniture's by class name.
 */
public final class ApplianceTooltips {
    private static final String CRAYFISH_BLOCKS = "com.mrcrayfish.furniture.refurbished.block.";

    private ApplianceTooltips() {
    }

    /** The tooltip id of this block, or null if it has no special function worth explaining. */
    @Nullable
    public static String idFor(BlockState state) {
        Block block = state.getBlock();
        UrbanFixtures.Kind kind = UrbanFixtures.kindOf(block);
        if (kind != null) {
            return switch (kind) {
                case RADIATOR -> "steam_radiator";
                case FAN -> "fan";
                case WASHER -> "washer";
                case DRYER -> "dryer";
                case DISHWASHER -> "dishwasher";
                case OVEN -> "oven";
                case MICROWAVE -> "microwave";
                case STOVE -> "stove";
                case FRIDGE -> "fridge";
                case FREEZER -> "freezer";
                case TOILET -> "toilet";
                case SHOWER -> "shower";
                case BATHTUB -> "bathtub";
                default -> null;
            };
        }
        if (UrbanFixtures.lanternBlocks().contains(block)) {
            return "lantern";
        }
        if (UrbanFixtures.floorLampBlocks().contains(block)) {
            return "floor_lamp";
        }
        for (Class<?> c = block.getClass(); c != null && c != Block.class; c = c.getSuperclass()) {
            String name = c.getName();
            if (name.startsWith(CRAYFISH_BLOCKS)) {
                switch (name.substring(CRAYFISH_BLOCKS.length())) {
                    case "FridgeBlock":
                        return "fridge";
                    case "FreezerBlock":
                        return "freezer";
                    case "ToiletBlock":
                        return "toilet";
                    default:
                        break;
                }
            }
        }
        return null;
    }
}
