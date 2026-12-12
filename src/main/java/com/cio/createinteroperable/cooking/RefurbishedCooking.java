package com.cio.createinteroperable.cooking;

import com.mrcrayfish.furniture.refurbished.block.BlockProperties;
import com.mrcrayfish.furniture.refurbished.block.StoveBlock;
import com.mrcrayfish.furniture.refurbished.blockentity.FryingPanBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Shared cooking heat between Refurbished Furniture and the Let's Do series (0.1.440).
 * Only reached from the {@code createinteroperable.letsdocooking.mixin.json} mixins,
 * which apply only with Refurbished Furniture installed.
 *
 * <ul>
 *     <li><b>Let's Do pot/pan on the RF stove:</b> the stove heats it while its {@code LIT}
 *     state is on. RF sets {@code LIT} = powered &amp;&amp; switched on (javap, RF 1.0.22
 *     {@code StoveBlockEntity.togglePower} and the power-change update), so an unpowered or
 *     switched-off stove stays cold. The stove is billed by its switch as before.</li>
 *     <li><b>RF frying pan on a Let's Do heat source:</b> RF's pan has no server tick; the
 *     RF stove drives it through {@code ICookingBlock} ({@code IProcessingBlock.processTick}).
 *     {@link #tickPan} does the same job when the block below is a {@link CookingHeat} source:
 *     progress while {@code canCook()}, {@code onCompleteCooking()} at {@code getTimeToCook()},
 *     {@code onStopCooking()} when the heat or the food goes away.</li>
 *     <li><b>Farmer's Delight cooking pot / skillet on the RF stove (0.1.442):</b> same rule,
 *     via their {@code isHeated(Level, BlockPos)} calls.</li>
 *     <li><b>Brewery Brew Oven next to the RF stove (0.1.442):</b> the brewing station takes no
 *     heat from below; its Brew Oven has its own {@code heat} state (off / weak / lit), lit by hand
 *     with furnace fuel, reset to off after every brew, and knocked to weak by the random "oven"
 *     brew event until stoked again (javap, Brewery 2.1.13: {@code BrewOvenBlock.useItemOn},
 *     {@code BrewstationBlockEntity.canBrew/brew}, {@code OvenEvent}). {@link #stokeBrewOvens}
 *     keeps a Brew Oven touching a lit RF stove (above it or beside it) at {@code lit}: the stove
 *     is its fuel. Brewery is touched by block id and property name only.</li>
 * </ul>
 */
public final class RefurbishedCooking {
    private RefurbishedCooking() {}

    private static final ResourceLocation BREW_OVEN = ResourceLocation.fromNamespaceAndPath("brewery", "brew_oven");
    private static final Direction[] BREW_OVEN_SIDES = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private static final int STOKE_INTERVAL = 10;

    /** Called from the RF stove's server tick: keeps any Brew Oven touching a lit stove lit. */
    public static void stokeBrewOvens(Level level, BlockPos pos, BlockState stove) {
        if ((level.getGameTime() + pos.asLong()) % STOKE_INTERVAL != 0 || !isLitStove(stove)) {
            return;
        }
        for (Direction side : BREW_OVEN_SIDES) {
            BlockPos ovenPos = pos.relative(side);
            BlockState oven = level.getBlockState(ovenPos);
            if (!BuiltInRegistries.BLOCK.getKey(oven.getBlock()).equals(BREW_OVEN)) {
                continue;
            }
            Property<?> heat = oven.getBlock().getStateDefinition().getProperty("heat");
            if (heat != null) {
                BlockState lit = withNamedValue(oven, heat, "lit");
                if (lit != oven) {
                    level.setBlock(ovenPos, lit, Block.UPDATE_ALL);
                }
            }
        }
    }

    private static <T extends Comparable<T>> BlockState withNamedValue(BlockState state, Property<T> property, String name) {
        return property.getValue(name)
                .filter(value -> !value.equals(state.getValue(property)))
                .map(value -> state.setValue(property, value))
                .orElse(state);
    }

    /** An RF stove (light or dark) that is powered and switched on. */
    public static boolean isLitStove(BlockState state) {
        return state.getBlock() instanceof StoveBlock
                && state.hasProperty(BlockProperties.LIT)
                && state.getValue(BlockProperties.LIT);
    }

    /** True when the pan sits on a lit Let's Do heat source (never the RF stove, which drives the pan itself). */
    public static boolean onCookingHeat(FryingPanBlockEntity pan) {
        Level level = pan.getLevel();
        if (level == null) {
            return false;
        }
        BlockState below = level.getBlockState(pan.getBlockPos().below());
        return !(below.getBlock() instanceof StoveBlock) && CookingHeat.isHeatSource(below);
    }

    /** Client view of "is the pan cooking" for its sizzle, smoke and audio when Let's Do heat is under it. */
    public static boolean cookingOnCookingHeat(FryingPanBlockEntity pan) {
        return onCookingHeat(pan) && pan.canCook();
    }

    /** Server tick added to the frying pan; does nothing unless Let's Do heat is under it. */
    public static void tickPan(Level level, BlockPos pos, FryingPanBlockEntity pan) {
        PanHeatState state = (PanHeatState) pan;
        int progress = state.cio$heatProgress();
        if (onCookingHeat(pan) && pan.canCook()) {
            int total = Math.max(1, pan.getTimeToCook());
            if (progress == 0) {
                pan.onStartCooking();
            }
            progress++;
            if (progress >= total) {
                pan.onCompleteCooking();
                progress = 0;
            }
            state.cio$setHeatProgress(progress);
            level.blockEntityChanged(pos);
        } else if (progress > 0) {
            pan.onStopCooking();
            state.cio$setHeatProgress(0);
            level.blockEntityChanged(pos);
        }
    }
}
