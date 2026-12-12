package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.urbandecor.UrbanToiletBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The places a TownTopia villager can drink from (special integration, see {@code TowntopiaThirst}), with real
 * quantities: one drink is {@link #DRINK_MB} mB.
 * <ul>
 *   <li>A filled Refurbished kitchen sink or basin: pulled from its fluid tank.</li>
 *   <li>A vanilla water cauldron: three levels of 333 mB each. A level cannot hold part of a level, so the mB drawn
 *       are counted per cauldron and a level goes when a whole one has been drawn. The count is saved
 *       with the world ({@link TowntopiaCauldronDraws}).</li>
 *   <li>A carried water bottle.</li>
 *   <li>A water source block, which is never used up.</li>
 * </ul>
 * Nothing here names a Refurbished class, so this class loads without the mod.
 */
public final class TowntopiaWater {
    public static final int DRINK_MB = 250;
    /** One toilet flush: 250 mB from its tank (Refurbished's own flush uses none; my pick). */
    public static final int FLUSH_MB = 250;
    private static final int CAULDRON_LEVEL_MB = 333;

    private TowntopiaWater() {
    }

    // --- water bottles ----------------------------------------------------------------------------------------

    public static ItemStack waterBottle() {
        return PotionContents.createItemStack(Items.POTION, Potions.WATER);
    }

    public static boolean isWaterBottle(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(Potions.WATER);
    }

    // --- Refurbished sinks and basins (the Refurbished types live in TowntopiaRefurbishedSinks) -----------------

    public static boolean isSink(BlockState state) {
        return "refurbished_furniture".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())
            && TowntopiaRefurbishedSinks.isSink(state);
    }

    /** Water in the sink or basin at {@code pos}, in mB (0 when empty or holding anything else). */
    public static long sinkMb(Level level, BlockPos pos) {
        return TowntopiaRefurbishedSinks.mb(level, pos);
    }

    /** Pulls one drink from the sink's tank; false when there is not enough water. */
    public static boolean drawSink(Level level, BlockPos pos) {
        return TowntopiaRefurbishedSinks.draw(level, pos, DRINK_MB);
    }

    /** Water in the tank of any Refurbished fluid block (a toilet), in mB. */
    public static long tankMb(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof UrbanToiletBlockEntity urban) {
            return urban.tank().amount();
        }
        return TowntopiaRefurbishedSinks.mb(level, pos);
    }

    /** Pulls {@code mb} from that tank; false when there is not enough water. */
    public static boolean drawTank(Level level, BlockPos pos, int mb) {
        if (level.getBlockEntity(pos) instanceof UrbanToiletBlockEntity urban) {
            return urban.tank().amount() >= mb && urban.tank().take(mb) == mb;
        }
        return TowntopiaRefurbishedSinks.draw(level, pos, mb);
    }

    // --- vanilla cauldrons -------------------------------------------------------------------------------------

    public static boolean isWaterCauldron(BlockState state) {
        return state.is(Blocks.WATER_CAULDRON);
    }

    private static int drawn(Level level, BlockPos pos, int levels) {
        return level instanceof ServerLevel server ? TowntopiaCauldronDraws.of(server).drawn(pos, levels) : 0;
    }

    /** Water left in the cauldron in mB: its levels at 333 each, less what has been drawn (saved with the world). */
    public static int cauldronMb(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!isWaterCauldron(state)) {
            return 0;
        }
        int levels = state.getValue(LayeredCauldronBlock.LEVEL);
        return levels * CAULDRON_LEVEL_MB - drawn(level, pos, levels);
    }

    public static boolean drawCauldron(Level level, BlockPos pos) {
        if (cauldronMb(level, pos) < DRINK_MB || !(level instanceof ServerLevel server)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        int levels = state.getValue(LayeredCauldronBlock.LEVEL);
        int debt = drawn(level, pos, levels) + DRINK_MB;
        while (debt >= CAULDRON_LEVEL_MB && levels > 0) {
            debt -= CAULDRON_LEVEL_MB;
            levels--;
        }
        TowntopiaCauldronDraws draws = TowntopiaCauldronDraws.of(server);
        if (levels <= 0) {
            level.setBlock(pos, Blocks.CAULDRON.defaultBlockState(), 3);
            draws.forget(pos);
        } else {
            if (levels != state.getValue(LayeredCauldronBlock.LEVEL)) {
                level.setBlock(pos, state.setValue(LayeredCauldronBlock.LEVEL, levels), 3);
            }
            draws.set(pos, levels, debt);
        }
        return true;
    }

    // --- open water ----------------------------------------------------------------------------------------------

    public static boolean isWaterSource(Level level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.isSource() && fluid.is(FluidTags.WATER);
    }
}
