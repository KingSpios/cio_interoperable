package com.cio.createinteroperable;

import net.minecraft.world.item.Item;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.simibubi.create.AllCreativeModeTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The one and only creative tab for all of Create: Interoperable. Modules
 * (see {@link com.cio.createinteroperable.modules.CIOModules}) never make a tab
 * of their own: they {@link #add} their items to a {@link Section} of this one
 * while registering, so the tab only ever lists items whose mods are present.
 *
 * <p>Pattern lifted from CEE's own CEECreativeTab (decompiled): a
 * DeferredRegister keyed on Registries.CREATIVE_MODE_TAB, positioned via
 * withTabsBefore relative to one of Create's own tabs, and an explicit
 * displayItems list rather than a registry scan.</p>
 *
 * <p>Sections (see {@link Section}) are shown top to bottom in enum order, each
 * under its own banner; inside a section, entries appear in registration order. The icon is
 * the highest-priority {@link #offerIcon offer}: {@link CIOItems#TAB_ICON} (an
 * enlarged Domestic Power Kit) when either grid mod's Power Kits exist, else the
 * Steam Outlet. The Brass Heater is registered
 * content (reachable via /give) but deliberately not listed, and so are the
 * CPG / CEE Redstone Switches (experimental branch only). The Steam Hearth and
 * Aircon parts are listed only while {@link TemperatureMods#climateBlocksEnabled()}
 * (see {@link #CLIMATE_BLOCKS}).</p>
 */
public class CIOCreativeTab {
    private static final DeferredRegister<CreativeModeTab> REGISTER =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CreateInteroperable.ID);

    /**
     * Tab layout, top to bottom. Each section that has items starts on its own
     * row under an animated banner (drawn client-side by
     * {@code ui.client.CreativeTabBanners}, Create: Aeronautics / Simulated
     * style). {@link #id} names the banner texture
     * {@code textures/gui/creative_banner/<id>.png} and the lang key
     * {@code createinteroperable.creative_section.<id>}.
     */
    public enum Section {
        /** Electro Energetics devices. */
        ELECTRO_ENERGETICS("electro_energetics"),
        /** CC: Tweaked + ComputerCraft CEE Addon content: radio phones, relay, microphone, Radio Goggles. */
        COMPUTER_ENERGETICS("computer_energetics"),
        /** Power Grid devices. */
        POWER_GRID("power_grid"),
        /** PG<->CEE bridge content, the Interoperable Telephone and the manual. */
        INTEROPERABLE("interoperable"),
        /** Steam Outlet, radiators, aircon, thermostat, Copycat Pipe Casing. Titled after the temperature mod in use. */
        CLIMATE("climate"),
        /** Third-party furniture and appliance content (Iden's Decor switches). */
        FURNITURE("furniture"),
        /** Texel Utopia: CIO lists none itself now (its blocks moved to Texel Utopia in 0.1.472); kept for the manual tab. */
        TEXEL_UTOPIA("texel_utopia"),
        /** Experimental content (Mini Display Link, the 3-phase transformers, the inverters and rectifiers, WIP-labelled). */
        EXPERIMENTAL("experimental");

        private final String id;

        Section(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private record Entry(Section section, Supplier<? extends ItemLike> item, BooleanSupplier shown) {
    }

    /** Visibility of the Steam Hearth and Aircon parts; pass to {@link #add(Section, Supplier, BooleanSupplier)}. */
    public static final BooleanSupplier CLIMATE_BLOCKS = TemperatureMods::climateBlocksEnabled;


    private static final List<Entry> ENTRIES = new ArrayList<>();
    /** Items per section (by ordinal) the last time the tab's contents were built. */
    private static volatile int[] sectionCounts = new int[Section.values().length];
    private static Supplier<? extends ItemLike> icon = CIOItems.STEAM_OUTLET;
    private static int iconPriority = 0;

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB =
            REGISTER.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.createinteroperable"))
                    .withTabsBefore(AllCreativeModeTabs.PALETTES_CREATIVE_TAB.getId())
                    .icon(() -> new ItemStack(icon.get()))
                    .displayItems((params, output) -> {
                        int[] counts = new int[Section.values().length];
                        ENTRIES.stream()
                                .filter(entry -> entry.shown().getAsBoolean())
                                .sorted(Comparator.comparing(Entry::section)) // stable: keeps registration order
                                .forEach(entry -> {
                                    output.accept(entry.item().get());
                                    counts[entry.section().ordinal()]++;
                                });
                        sectionCounts = counts;
                    })
                    .build());

    /** Lists an item in this tab. Call while registering (mod construction). */
    public static void add(Section section, Supplier<? extends ItemLike> item) {
        add(section, item, () -> true);
    }

    /** Lists an item in this tab while {@code shown} holds, checked each time the tab's contents are built. */
    public static void add(Section section, Supplier<? extends ItemLike> item, BooleanSupplier shown) {
        ENTRIES.add(new Entry(section, item, shown));
    }

    /**
     * How many items each section (by ordinal) put in the tab the last time its
     * contents were built, in tab order. The banner layout trusts these only
     * when they add up to the tab's real item count (another mod adding to this
     * tab through NeoForge's event turns the banners off rather than misplacing them).
     */
    public static int[] sectionCounts() {
        return sectionCounts.clone();
    }

    /** The items {@code section} lists right now, in tab order (the Interoperable Manual's overview pages). */
    public static List<ItemStack> itemsIn(Section section) {
        return ENTRIES.stream()
                .filter(entry -> entry.section() == section && entry.shown().getAsBoolean())
                .map(entry -> new ItemStack(entry.item().get()))
                .toList();
    }

    /** Whether {@code item} is listed under {@code section}. */
    public static boolean isListed(Section section, Item item) {
        return ENTRIES.stream().anyMatch(entry -> entry.section() == section && entry.item().get().asItem() == item);
    }

    /** Proposes the tab icon; the highest priority wins (the Steam Outlet default is 0). */
    public static void offerIcon(int priority, Supplier<? extends ItemLike> item) {
        if (priority > iconPriority) {
            iconPriority = priority;
            icon = item;
        }
    }

    public static void register(IEventBus modEventBus) {
        add(Section.CLIMATE, CIOItems.STEAM_OUTLET);
        add(Section.CLIMATE, CIOItems.COPYCAT_PIPE_CASING);
        add(Section.CLIMATE, CIOItems.FLOORING_COPYCAT);
        add(Section.CLIMATE, CIOItems.RADIATOR_VALVE_NORTH, CLIMATE_BLOCKS);
        add(Section.CLIMATE, CIOItems.RADIATOR_VALVE_SOUTH, CLIMATE_BLOCKS);
        add(Section.CLIMATE, CIOItems.AIRCON_INTAKE, CLIMATE_BLOCKS);
        add(Section.CLIMATE, CIOItems.THERMOSTAT, CLIMATE_BLOCKS);
        add(Section.CLIMATE, CIOItems.AIRCON_VENTER, CLIMATE_BLOCKS);
        add(Section.CLIMATE, CIOItems.STEAM_BUCKET);
        add(Section.CLIMATE, CIOItems.HOT_AIR_BUCKET);
        add(Section.CLIMATE, CIOItems.COLD_AIR_BUCKET);
        add(Section.EXPERIMENTAL, CIOItems.MINI_DISPLAY_LINK);
        add(Section.INTEROPERABLE, CIOItems.INTEROPERABLE_MANUAL);
        REGISTER.register(modEventBus);
    }
}
