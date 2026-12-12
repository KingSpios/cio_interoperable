package com.cio.createinteroperable.pole;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;

import java.util.List;

/**
 * The pin ladder: step pins on two opposite sides of a Utility Pole block, staggered
 * 8 px (one side's pin at y 1, the other's at y 9), put on with any scaffolding (item tag
 * {@code utility_pole_pin_ladders}: vanilla's and Create's). A north or south face clicked
 * puts the pins east-west, an east or west face north-south. One block at a time, like the
 * riser; stored in {@link UtilityPoleLayout#pinLadder()}; model part {@code utility_pole/pin_ladder}
 * (the artist's {@code utility_pole_pin_ladders.json}, pins drawn east-west).
 *
 * <p>Climbing: a player whose feet are in the pole block or any of the eight around it,
 * at a pin-laddered block's height, climbs as in scaffolding: walking into the pole or
 * jumping goes up, letting go stays put, sneaking comes down
 * ({@code mixin/PoleLadderClimbMixin}). An invisible ring of scaffolding round the pole.</p>
 */
public final class UtilityPolePinLadders {
    public static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM, CreateInteroperable.rl("utility_pole_pin_ladders"));
    /** The scaffoldings given back, by the number kept in the layout (anything else in the tag gives vanilla's). */
    private static final List<ResourceLocation> KNOWN = List.of(
            ResourceLocation.withDefaultNamespace("scaffolding"),
            ResourceLocation.fromNamespaceAndPath("create", "andesite_scaffolding"),
            ResourceLocation.fromNamespaceAndPath("create", "brass_scaffolding"),
            ResourceLocation.fromNamespaceAndPath("create", "copper_scaffolding"));

    private UtilityPolePinLadders() {
    }

    public static boolean isLadderItem(ItemStack stack) {
        return stack.is(ITEMS);
    }

    /** The pins' axis for a click on {@code face}: across the clicked face. */
    public static Direction.Axis axisFor(Direction face) {
        return face.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z;
    }

    /** The number {@link #itemBack} turns back into the scaffolding that put the ladder on. */
    public static int itemNumber(ItemStack stack) {
        return Math.max(0, KNOWN.indexOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    public static ItemStack itemBack(UtilityPoleLayout layout) {
        int number = layout.pinLadder() >> 2;
        if (number > 0 && number < KNOWN.size() && BuiltInRegistries.ITEM.containsKey(KNOWN.get(number))) {
            return new ItemStack(BuiltInRegistries.ITEM.get(KNOWN.get(number)));
        }
        return new ItemStack(Items.SCAFFOLDING);
    }

    /** Whether {@code entity} is a player in the ring round a pin-laddered pole block at its feet' height. */
    public static boolean inRing(BlockGetter level, Entity entity) {
        if (!(entity instanceof Player player) || player.isSpectator() || player.getAbilities().flying) {
            return false;
        }
        BlockPos feet = entity.blockPosition();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                at.set(feet.getX() + dx, feet.getY(), feet.getZ() + dz);
                if (level.getBlockState(at).getBlock() instanceof UtilityPoleBlock<?>
                        && UtilityPoleBlock.layoutAt(level, at).pinLadder() != 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
