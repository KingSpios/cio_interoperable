package com.cio.createinteroperable;

import com.cio.createinteroperable.urbandecor.UrbanColdMenu;
import com.cio.createinteroperable.urbandecor.UrbanCookerMenu;
import com.cio.createinteroperable.urbandecor.UrbanWasherMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Menu types. Registered on every install like the soft-mod block entity types
 * ({@link CIOBlockEntities#URBAN_FIXTURE}): a menu type costs nothing, and a
 * client has to know it whether or not the block that opens it is around.
 */
public final class CIOMenus {
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, CreateInteroperable.ID);

    /** The Urban Decor washing machine's drum ({@code UrbanWashingMachineBlockEntity}). */
    public static final DeferredHolder<MenuType<?>, MenuType<UrbanWasherMenu>> URBAN_WASHER =
            MENUS.register("urban_washer", () -> new MenuType<>(UrbanWasherMenu::new, FeatureFlags.DEFAULT_FLAGS));

    /** Urban Decor's oven, microwave and stove ({@code UrbanOvenNodeMixin}, {@code UrbanFurnaceNodeMixin}). */
    public static final DeferredHolder<MenuType<?>, MenuType<UrbanCookerMenu>> URBAN_COOKER =
            MENUS.register("urban_cooker", () -> new MenuType<>(UrbanCookerMenu::new, FeatureFlags.DEFAULT_FLAGS));

    /** Urban Decor's fridge and freezer ({@code UrbanColdNodeMixin}). */
    public static final DeferredHolder<MenuType<?>, MenuType<UrbanColdMenu>> URBAN_COLD =
            MENUS.register("urban_cold", () -> new MenuType<>(UrbanColdMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private CIOMenus() {
    }

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
