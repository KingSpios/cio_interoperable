package com.cio.createinteroperable.compat;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Extra dishes for TownTopia's cook (special integration, see {@link TowntopiaDoors#active()}): Let's Do recipes whose
 * ingredients the village can actually supply (vanilla produce and meat, plus the Farm &amp; Charm crops the farmer now
 * plants). Each entry was read from the addon's own recipe JSON (Farm &amp; Charm {@code crafting_bowl} / {@code stove} /
 * {@code pot_cooking} / {@code roaster}, Candlelight {@code pot_cooking}); a tag is replaced by the item it lists first.
 * An entry whose items are not all registered (the addon is missing) is skipped.
 *
 * <p>TownTopia keeps its recipes and the cook's settings rows in static lists, so the mixins wrap the
 * {@code List.of(array)} call that builds each of them and hand it the longer array. The records involved are
 * TownTopia's own (one of them private), so they are built reflectively from the class of the first existing element.
 *
 * <p>Left out on purpose: dishes needing flour, dough, pasta, bacon, lamb ham, water bottles, honey or alpine salt (nobody
 * in a village makes those), and Farm &amp; Charm's cooked cod / salmon, whose settings id ({@code stock_cooked_cod})
 * would collide with the vanilla dishes' rows.
 */
public final class TowntopiaCookbook {
    private static final String HEAT = " Cooked on a smoker (fastest), furnace or campfire.";
    private static final String TABLE = " Made at a crafting table.";
    private static final String BOWL = " The bowl is used up; the cook crafts bowls from planks (or cuts a log into planks) if storage has none.";

    /** {@code rank} 0 = take the nutrition from the item's food; the intermediate (butter) ranks first so it is made early. */
    private record Entry(String result, int out, boolean heat, int rank, int stock, String label, String needs, String... inputs) {
    }

    private record Resolved(Entry entry, Item result, Map<Item, Integer> inputs, int nutrition) {
    }

    private static final List<Entry> ENTRIES = List.of(
        new Entry("farm_and_charm:butter", 4, false, 14, 16, "Butter",
            "Needs 1 milk bucket and makes 4 butter (the bucket is used up). An ingredient for other dishes." + TABLE,
            "minecraft:milk_bucket:1"),
        new Entry("farm_and_charm:oatmeal_with_strawberries", 2, false, 0, 16, "Oatmeal with Strawberries",
            "Needs 1 milk bucket (used up), 1 oat and 1 strawberry, and makes 2." + TABLE,
            "minecraft:milk_bucket:1", "farm_and_charm:oat:1", "farm_and_charm:strawberry:1"),
        new Entry("farm_and_charm:potato_soup", 1, true, 0, 16, "Potato Soup",
            "Needs 1 potato, 1 onion and a bowl." + BOWL + HEAT,
            "minecraft:potato:1", "farm_and_charm:onion:1", "minecraft:bowl:1"),
        new Entry("candlelight:potroast", 1, true, 0, 16, "Pot Roast",
            "Needs 1 raw beef, 1 potato, 1 carrot, 1 onion and a bowl." + BOWL + HEAT,
            "minecraft:beef:1", "minecraft:potato:1", "minecraft:carrot:1", "farm_and_charm:onion:1", "minecraft:bowl:1"),
        new Entry("farm_and_charm:stuffed_chicken", 1, true, 0, 16, "Stuffed Chicken",
            "Needs 1 raw chicken, 1 onion and 1 carrot." + HEAT,
            "minecraft:chicken:1", "farm_and_charm:onion:1", "minecraft:carrot:1"),
        new Entry("farm_and_charm:stuffed_rabbit", 1, true, 0, 16, "Stuffed Rabbit",
            "Needs 1 raw rabbit, 1 onion and 1 carrot." + HEAT,
            "minecraft:rabbit:1", "farm_and_charm:onion:1", "minecraft:carrot:1"),
        new Entry("farm_and_charm:roasted_corn", 1, true, 0, 16, "Roasted Corn",
            "Needs 2 corn and 1 butter." + HEAT,
            "farm_and_charm:corn:2", "farm_and_charm:butter:1"),
        new Entry("farm_and_charm:beef_patty_with_vegetables", 2, true, 0, 16, "Beef Patty with Vegetables",
            "Needs 1 raw beef, 1 carrot, 1 butter, 1 potato, 1 beetroot, 1 lettuce and a bowl, and makes 2." + BOWL + HEAT,
            "minecraft:beef:1", "minecraft:carrot:1", "farm_and_charm:butter:1", "minecraft:potato:1", "minecraft:beetroot:1",
            "farm_and_charm:lettuce:1", "minecraft:bowl:1"),
        new Entry("farm_and_charm:barley_patties_with_potatoes", 2, true, 0, 16, "Barley Patties with Potatoes",
            "Needs 2 barley, 1 potato, 1 butter, 1 egg, 1 lettuce and a bowl, and makes 2." + BOWL + HEAT,
            "farm_and_charm:barley:2", "minecraft:potato:1", "farm_and_charm:butter:1", "minecraft:egg:1",
            "farm_and_charm:lettuce:1", "minecraft:bowl:1")
    );

    private static volatile List<Resolved> resolved;

    private TowntopiaCookbook() {
    }

    /** The cook's recipe array with the extra dishes appended; unchanged while the integration is off. */
    public static Object[] withRecipes(Object[] recipes) {
        if (!TowntopiaDoors.active() || recipes.length == 0) {
            return recipes;
        }
        Class<?> type = recipes[0].getClass();
        List<Object> out = new ArrayList<>(Arrays.asList(recipes));
        try {
            Constructor<?> ctor = type.getDeclaredConstructor(Item.class, int.class, Map.class, boolean.class, int.class);
            ctor.setAccessible(true);
            for (Resolved r : resolved()) {
                out.add(ctor.newInstance(r.result(), r.entry().out(), r.inputs(), r.entry().heat(), r.nutrition()));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            CreateInteroperable.LOGGER.warn("[tt33] cook recipes not extended: {}", e.toString());
            return recipes;
        }
        return out.toArray((Object[]) Array.newInstance(type, 0));
    }

    /** The cook's settings rows (recipe switch + stock target per dish) with the same dishes appended. */
    public static Object[] withDishes(Object[] dishes) {
        if (!TowntopiaDoors.active() || dishes.length == 0) {
            return dishes;
        }
        Class<?> type = dishes[0].getClass();
        List<Object> out = new ArrayList<>(Arrays.asList(dishes));
        try {
            Constructor<?> ctor = type.getDeclaredConstructor(String.class, String.class, int.class, String.class);
            ctor.setAccessible(true);
            for (Resolved r : resolved()) {
                out.add(ctor.newInstance(r.entry().result(), r.entry().label(), r.entry().stock(), r.entry().needs()));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            CreateInteroperable.LOGGER.warn("[tt33] cook settings not extended: {}", e.toString());
            return dishes;
        }
        return out.toArray((Object[]) Array.newInstance(type, 0));
    }

    private static List<Resolved> resolved() {
        List<Resolved> list = resolved;
        if (list == null) {
            List<Resolved> built = new ArrayList<>();
            for (Entry entry : ENTRIES) {
                Resolved r = resolve(entry);
                if (r != null) {
                    built.add(r);
                }
            }
            resolved = list = List.copyOf(built);
        }
        return list;
    }

    private static Resolved resolve(Entry entry) {
        Item result = item(entry.result());
        if (result == null) {
            return null;
        }
        Map<Item, Integer> inputs = new LinkedHashMap<>();
        for (String spec : entry.inputs()) {
            int colon = spec.lastIndexOf(':');
            Item item = item(spec.substring(0, colon));
            if (item == null) {
                return null;
            }
            inputs.merge(item, Integer.parseInt(spec.substring(colon + 1)), Integer::sum);
        }
        int nutrition = entry.rank();
        if (nutrition == 0) {
            FoodProperties food = new ItemStack(result).get(DataComponents.FOOD);
            nutrition = food != null ? Math.min(13, Math.max(1, food.nutrition())) : 6;
        }
        return new Resolved(entry, result, Collections.unmodifiableMap(inputs), nutrition);
    }

    private static Item item(String id) {
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id));
        return item.isPresent() && item.get() != Items.AIR ? item.get() : null;
    }
}
