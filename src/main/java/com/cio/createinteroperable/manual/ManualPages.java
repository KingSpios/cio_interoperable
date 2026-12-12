package com.cio.createinteroperable.manual;

import com.cio.createinteroperable.CIOCreativeTab.Section;
import com.cio.createinteroperable.compat.Mods;
import net.neoforged.neoforge.common.ModConfigSpec;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.cio.createinteroperable.CIOConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * What the Interoperable Manual says: its categories (the creative tab's sections, plus Start) and
 * its pages, each a stack of paper notes. Data only, no client types: the screen
 * ({@code manual.client.ManualScreen}) lays it out, and every word lives in the lang files under
 * the keys built here ({@link #allKeys()} is what {@code ManualPagesTest} checks in all six).
 *
 * <p>Note text conventions: paragraphs split on {@code \n}; a paragraph starting {@code "- "} is a
 * bullet; {@code _words_} are highlighted, as in Create's item descriptions.</p>
 *
 * <p>To add a page: append it to {@link #PAGES}, list its items (the first is its icon and the
 * block a sneak-click opens it for), then add {@code manual.page.<id>.title / .summary} and each
 * note's {@code .title / .body} (or pin rows) to all six lang files.</p>
 */
public final class ManualPages {
    private ManualPages() {
    }

    public static final String PREFIX = "manual.";

    /** The tabs along the top: Start, then the creative tab's sections in their order. */
    public enum Category {
        START("start", null),
        ELECTRO_ENERGETICS("electro_energetics", Section.ELECTRO_ENERGETICS),
        COMPUTER_ENERGETICS("computer_energetics", Section.COMPUTER_ENERGETICS),
        POWER_GRID("power_grid", Section.POWER_GRID),
        INTEROPERABLE("interoperable", Section.INTEROPERABLE),
        CLIMATE("climate", Section.CLIMATE),
        FURNITURE("furniture", Section.FURNITURE),
        TEXEL_UTOPIA("texel_utopia", Section.TEXEL_UTOPIA),
        EXPERIMENTAL("experimental", Section.EXPERIMENTAL),
        /** CIO's config, one page per section, read from {@link CIOConfig#SPEC} (no creative section). */
        SETTINGS("settings", null);

        private final String id;
        @Nullable
        private final Section section;

        Category(String id, @Nullable Section section) {
            this.id = id;
            this.section = section;
        }

        public String id() {
            return id;
        }

        /** The creative tab section it follows, or null for Start. */
        @Nullable
        public Section section() {
            return section;
        }

        /** Short tab label. */
        public String tabKey() {
            return PREFIX + "category." + id;
        }

        /** What the section is about, on its overview page. */
        public String blurbKey() {
            return PREFIX + "category." + id + ".blurb";
        }
    }

    /** The kinds of paper a note is written on. */
    public enum Paper {
        /** Cream, ruled, a red pin. */
        NOTE,
        /** Yellow, taped on. */
        STICKY,
        /** Pale blue index card. */
        TIP,
        /** Pink, with a hazard band: limits and things that break. */
        WARN
    }

    /** Pin legend colours (the dot drawn in front of a pin row). */
    public enum PinColor {
        POSITIVE(0xFFD8473A),
        NEGATIVE(0xFF35353B),
        TAP(0xFFE3B53A),
        FEED(0xFF57B05A),
        BREAKER(0xFF8A8A92),
        CPG(0xFFD08A4E),
        CEE(0xFF4F9BD8),
        DATA(0xFF9A7BE0);

        private final int argb;

        PinColor(int argb) {
            this.argb = argb;
        }

        public int argb() {
            return argb;
        }
    }

    public enum NoteKind {
        /** Title and body text. */
        TEXT,
        /** Title and a legend of pins, one row per pin. */
        PINS,
        /** Title, a row of item icons (clickable to their pages) and body text. */
        ITEMS,
        /**
         * One config option, read live from {@link CIOConfig#SPEC}: {@code items} = [path "section.key", its translation
         * key without the mod prefix]. Title and body are the config's own translation and tooltip.
         */
        CONFIG,
        /** A locale: its flag ({@code textures/gui/manual/flags/<id>.png}), its name and code, and a line in that language. */
        FLAG,
        /** Title and one row per mod ({@code items} = "modid>pageId"): an installed / missing lamp and a line of text. */
        MODS,
        /**
         * Title, body and one big key per Generator Balance mode ({@code items} = the mode names; key labels like pin
         * rows). The keys send the choice to the server, which only accepts it from an operator.
         */
        BUTTONS,
        /**
         * Title, the live value of one mod's generator setting read from its own config ({@code items} = ["cee"] or ["cpg"]),
         * what it gives per SU, and body text. Yellow paper while the value is not the mod's default.
         */
        VALUES
    }

    /** A tag on a page's sidebar row and header card. */
    public enum Badge {
        NONE,
        /** Work in progress: the page explains what does not work yet. */
        WIP,
        /** A topic: how a mechanic works, not one block. */
        TOPIC,
        /** Advanced: assumes the reader already knows the mechanic it builds on. */
        ADVANCED
    }

    /** One paper note. {@code pins} for PINS notes, {@code items} (registry ids) for ITEMS notes. */
    public record Note(String id, NoteKind kind, Paper paper, boolean wide, List<PinColor> pins, List<String> items) {
    }

    /**
     * A page: listed under each of {@code categories}; {@code items} = the blocks it covers (first =
     * its icon); {@code requires} = mods named on its header card; {@code related} = See also; {@code badge} = its
     * tag; {@code icon} = an icon item that is not one of its blocks (topics), or null.
     */
    public record Page(String id, List<Category> categories, List<String> items, List<Mods> requires, List<Note> notes,
                       List<String> related, Badge badge, @Nullable String icon) {
        /** The config section a generated settings page shows, or null. */
        @Nullable
        public String configSection() {
            return id.startsWith(CONFIG_PAGE) ? id.substring(CONFIG_PAGE.length()) : null;
        }

        public String titleKey() {
            return configSection() != null ? "configuration." + configSection() : PREFIX + "page." + id + ".title";
        }

        public String summaryKey() {
            return configSection() != null ? PREFIX + "settings.summary" : PREFIX + "page." + id + ".summary";
        }

        public String noteTitleKey(Note note) {
            return note.kind() == NoteKind.CONFIG ? note.items().get(1) : PREFIX + "page." + id + "." + note.id() + ".title";
        }

        public String noteBodyKey(Note note) {
            return note.kind() == NoteKind.CONFIG ? note.items().get(1) + ".tooltip"
                    : PREFIX + "page." + id + "." + note.id() + ".body";
        }

        /** Pin row {@code i} of a PINS note (1-based in the lang files). */
        public String pinKey(Note note, int i) {
            return PREFIX + "page." + id + "." + note.id() + "." + (i + 1);
        }

        @Nullable
        public String iconItem() {
            return icon != null ? icon : items.isEmpty() ? null : items.get(0);
        }
    }

    private static final String CIO = "createinteroperable:";

    /** Pages that only show when every mod on their header card is installed (they are about the mods working together). */
    public static final java.util.Set<String> NEEDS_ALL_REQUIRES = java.util.Set.of("generator_balance");

    private static Note text(String id, Paper paper) {
        return new Note(id, NoteKind.TEXT, paper, false, List.of(), List.of());
    }

    private static Note wide(String id, Paper paper) {
        return new Note(id, NoteKind.TEXT, paper, true, List.of(), List.of());
    }

    /** A Supported Languages note for one locale; the note id is the locale code (its title and body are that language's own words). */
    private static Note flag(String locale) {
        return new Note(locale, NoteKind.FLAG, Paper.NOTE, false, List.of(), List.of());
    }

    /** Mod rows, each "modid>pageId" (empty page id: no page to open); text keys like pin rows. */
    private static Note mods(String id, String... rows) {
        return new Note(id, NoteKind.MODS, Paper.NOTE, true, List.of(), List.of(rows));
    }

    /** A {@link NoteKind#MODS} row's mod id. */
    public static String rowMod(String row) {
        return row.substring(0, row.indexOf('>'));
    }

    /** A {@link NoteKind#MODS} row's page id, or null. */
    @Nullable
    public static String rowPage(String row) {
        String page = row.substring(row.indexOf('>') + 1);
        return page.isEmpty() ? null : page;
    }

    /** The Generator Balance mode keys: one big key per {@link com.cio.createinteroperable.generation.GeneratorBalance.Mode}. */
    private static Note buttons(String id, Paper paper) {
        return new Note(id, NoteKind.BUTTONS, paper, true, List.of(),
                Arrays.stream(com.cio.createinteroperable.generation.GeneratorBalance.Mode.values()).map(Enum::name).toList());
    }

    /** A live read-out of one mod's generator setting: {@code which} is "cee" or "cpg". */
    private static Note values(String id, Paper paper, String which) {
        return new Note(id, NoteKind.VALUES, paper, false, List.of(), List.of(which));
    }

    private static Note pins(String id, PinColor... colors) {
        return new Note(id, NoteKind.PINS, Paper.NOTE, false, List.of(colors), List.of());
    }

    private static Note items(String id, String... items) {
        return items(id, Paper.NOTE, items);
    }

    /** An icon row on the given paper. Ids without a namespace are CIO's; others (another mod's) stay as given. */
    private static Note items(String id, Paper paper, String... items) {
        return new Note(id, NoteKind.ITEMS, paper, true, List.of(), Arrays.stream(items).map(ManualPages::full).toList());
    }

    /** A CIO item id for a bare name, any other {@code namespace:path} as it is. */
    private static String full(String id) {
        return id.indexOf(':') >= 0 ? id : CIO + id;
    }

    private static Page page(String id, List<Category> categories, List<String> items, List<Mods> requires,
                             List<String> related, Note... notes) {
        return new Page(id, categories, items.stream().map(ManualPages::full).toList(), requires, List.of(notes), related,
                Badge.NONE, null);
    }

    /** Tags a page Work in progress. */
    private static Page wip(Page p) {
        return new Page(p.id(), p.categories(), p.items(), p.requires(), p.notes(), p.related(), Badge.WIP, p.icon());
    }

    /** Tags a page Advanced. */
    private static Page advanced(Page p) {
        return new Page(p.id(), p.categories(), p.items(), p.requires(), p.notes(), p.related(), Badge.ADVANCED, p.icon());
    }

    /** Shows a page with {@code icon} (a CIO item id) that is not one of its blocks; keeps its badge. */
    private static Page icon(String icon, Page p) {
        return new Page(p.id(), p.categories(), p.items(), p.requires(), p.notes(), p.related(), p.badge(), full(icon));
    }

    /** Makes a page a Topic, shown with {@code icon} (a CIO item id). */
    private static Page topic(String icon, Page p) {
        return new Page(p.id(), p.categories(), p.items(), p.requires(), p.notes(), p.related(), Badge.TOPIC, full(icon));
    }

    /** Generated settings pages are "config_<section>". */
    public static final String CONFIG_PAGE = "config_";

    private static final List<Page> WRITTEN = List.of(
            // --- Start -------------------------------------------------------------------
            page("welcome", List.of(Category.START), List.of("interoperable_manual"), List.of(), List.of("compatibility", "languages", "wires", "telephones", "simple_voice_chat"),
                    wide("what", Paper.NOTE),
                    text("names", Paper.STICKY),
                    text("howto", Paper.NOTE),
                    text("missing", Paper.TIP)),
            page("wires", List.of(Category.START), List.of(), List.of(), List.of("grid_coupler", "utility_poles", "pantographs"),
                    text("two_grids", Paper.NOTE),
                    text("loop", Paper.STICKY),
                    text("pins", Paper.NOTE),
                    text("goggles", Paper.NOTE),
                    text("long", Paper.TIP)),
            topic("double_coupler", page("generator_balance", List.of(Category.START, Category.INTEROPERABLE), List.of(),
                    List.of(Mods.POWER_GRID, Mods.ELECTRO_ENERGETICS), List.of("grid_coupler", "wires", "power_kits"),
                    text("gap", Paper.NOTE),
                    text("example", Paper.STICKY),
                    text("why", Paper.NOTE),
                    buttons("choose", Paper.WARN),
                    text("cee_file", Paper.NOTE),
                    text("cpg_file", Paper.NOTE),
                    values("cee_now", Paper.NOTE, "cee"),
                    values("cpg_now", Paper.NOTE, "cpg"),
                    text("server", Paper.TIP))),
            page("simple_voice_chat", List.of(Category.START), List.of(), List.of(Mods.SIMPLE_VOICE_CHAT),
                    List.of("telephones", "radio_telephone", "microphone", "compatibility"),
                    text("calls", Paper.NOTE),
                    text("line", Paper.NOTE),
                    text("phones", Paper.STICKY),
                    text("radio", Paper.NOTE),
                    text("computers", Paper.NOTE),
                    text("without", Paper.WARN),
                    text("loop", Paper.TIP),
                    text("config", Paper.TIP)),
            page("languages", List.of(Category.START), List.of(), List.of(), List.of("welcome", "compatibility"),
                    flag("en_us"),
                    flag("pt_br"),
                    flag("es_mx"),
                    flag("es_es"),
                    flag("fr_fr"),
                    flag("de_de"),
                    flag("pl_pl"),
                    flag("ru_ru")),
            page("compatibility", List.of(Category.START), List.of(), List.of(),
                    List.of("simple_voice_chat", "furniture_power", "plumbing"),
                    text("how", Paper.TIP),
                    mods("grids", "powergrid>power_kits", "electroenergetics>grid_coupler", "computercraft>radio_telephone", "computercraft_cee_addon>microphone", "voicechat>simple_voice_chat"),
                    mods("rails", "pantographsandwires>pantographs", "spanishcantilevers>pantographs", "createrailwaysnavigator>crn_displays", "mts>"),
                    mods("pipes", "pipesnphysics>pipes_n_physics", "createcasing>plumbing", "adchimneys>plumbing"),
                    mods("climate", "cold_sweat>heating_cooling", "legendarysurvivaloverhaul>heating_cooling", "dramaticdoors>heating_cooling", "mythrais>heating_cooling"),
                    mods("furniture", "refurbished_furniture>refurbished_furniture", "urban_decor>urban_decor", "furniture>letsdo_furniture", "beachparty>beachparty", "candlelight>candlelight", "farm_and_charm>plumbing", "alpinewhispers>alpine_whispers", "another_furniture>another_furniture", "bibliocraft>bibliocraft", "iden_decor>idens_decor", "farmersdelight>shared_cookware", "brewery>shared_cookware", "herbalbrews>shared_cookware", "bakery>shared_cookware", "meadow>shared_cookware"),
                    mods("screens", "vista>vista", "waterframes>waterframes", "waterframes_refurbished_compat>waterframes")),
            wip(page("pantographs", List.of(Category.START, Category.INTEROPERABLE), List.of(), List.of(Mods.PANTOGRAPHS_AND_WIRES, Mods.ELECTRO_ENERGETICS),
                    List.of("wires", "utility_poles"),
                    wide("wip", Paper.STICKY),
                    text("mirror", Paper.NOTE),
                    text("feed", Paper.NOTE),
                    text("pantograph", Paper.STICKY),
                    text("spanish", Paper.TIP))),

            // --- Interoperable -----------------------------------------------------------
            page("grid_coupler", List.of(Category.INTEROPERABLE), List.of("double_coupler"),
                    List.of(Mods.POWER_GRID, Mods.ELECTRO_ENERGETICS), List.of("mini_grid_coupler", "rectifiers", "wires"),
                    pins("pins", PinColor.CPG, PinColor.CEE),
                    text("flow", Paper.NOTE),
                    text("why", Paper.STICKY),
                    text("reverse", Paper.WARN),
                    text("ac", Paper.WARN),
                    text("goggles", Paper.TIP)),
            page("mini_grid_coupler", List.of(Category.INTEROPERABLE), List.of("mini_grid_coupler"),
                    List.of(Mods.POWER_GRID, Mods.ELECTRO_ENERGETICS), List.of("grid_coupler", "pole_fittings"),
                    pins("pins", PinColor.CPG, PinColor.CEE),
                    text("controls", Paper.NOTE),
                    text("limits", Paper.WARN),
                    text("mount", Paper.TIP)),
            page("telephones", List.of(Category.INTEROPERABLE, Category.POWER_GRID, Category.ELECTRO_ENERGETICS),
                    List.of("telephone", "cpg_telephone", "cee_telephone"),
                    List.of(), List.of("radio_telephone", "microphone", "utility_poles"),
                    items("models", "telephone", "cpg_telephone", "cee_telephone", "radio_telephone"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.TAP, PinColor.FEED, PinColor.BREAKER),
                    text("number", Paper.NOTE),
                    text("calling", Paper.NOTE),
                    text("remote", Paper.STICKY),
                    text("voice", Paper.NOTE),
                    text("extras", Paper.TIP)),

            // --- Electro Energetics / Power Grid -----------------------------------------
            page("utility_poles", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("utility_pole", "cpg_utility_pole"), List.of(), List.of("pole_fittings", "streetlights", "cee_connectors", "cpg_connectors", "telephones"),
                    items("kinds", "utility_pole", "cpg_utility_pole"),
                    text("build", Paper.NOTE),
                    text("pins", Paper.NOTE),
                    text("base", Paper.STICKY),
                    text("wood", Paper.TIP)),
            page("pole_fittings", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("utility_pole", "cpg_utility_pole"), List.of(), List.of("utility_poles", "streetlights", "three_phase_transformers"),
                    wide("brackets", Paper.NOTE),
                    text("facing", Paper.WARN),
                    text("signs", Paper.STICKY),
                    text("lights", Paper.NOTE),
                    text("wrench", Paper.TIP)),

            page("power_kits", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("deb_rectifier", "cee_deb_rectifier", "deb_rectifier_tier1", "cee_deb_rectifier_tier1",
                            "deb_rectifier_tier3", "cee_deb_rectifier_tier3"),
                    List.of(), List.of("industrial_kit", "pole_fittings"),
                    items("tiers", "deb_rectifier_tier1", "deb_rectifier", "deb_rectifier_tier3", "deb_rectifier_tier4",
                            "cee_deb_rectifier_tier1", "cee_deb_rectifier", "cee_deb_rectifier_tier3", "cee_deb_rectifier_tier4"),
                    text("intake", Paper.NOTE),
                    text("outlets", Paper.NOTE),
                    text("appliances", Paper.STICKY),
                    text("heat", Paper.WARN),
                    text("extras", Paper.TIP)),
            page("industrial_kit", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("deb_rectifier_tier4", "cee_deb_rectifier_tier4"), List.of(), List.of("power_kits"),
                    text("panel", Paper.NOTE),
                    text("levers", Paper.NOTE),
                    text("protection", Paper.STICKY),
                    text("limits", Paper.WARN),
                    text("meter", Paper.TIP)),
            page("streetlights", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("cee_streetlight", "cpg_streetlight"), List.of(), List.of("pole_fittings", "traffic_light", "letterino"),
                    text("wiring", Paper.NOTE),
                    text("bands", Paper.WARN),
                    text("styles", Paper.NOTE),
                    text("pole", Paper.TIP)),
            wip(page("letterino", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID), List.of("letterino", "cpg_letterino"), List.of(),
                    List.of("streetlights", "cee_connectors"),
                    wide("wip", Paper.STICKY),
                    text("chain", Paper.NOTE),
                    text("screen", Paper.NOTE),
                    text("size", Paper.STICKY),
                    text("fonts", Paper.TIP),
                    text("panels", Paper.TIP),
                    text("power", Paper.WARN))),
            page("cee_connectors", List.of(Category.ELECTRO_ENERGETICS), List.of("cee_mini_connector"), List.of(),
                    List.of("embedded_connectors", "utility_poles"),
                    text("mini", Paper.NOTE),
                    text("heights", Paper.NOTE),
                    text("why", Paper.STICKY)),
            wip(topic("utility_pole", page("utility_riser", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID), List.of(), List.of(),
                    List.of("utility_poles", "cee_connectors", "cpg_connectors"),
                    wide("wip", Paper.STICKY),
                    text("build", Paper.NOTE),
                    pins("pins", PinColor.CEE, PinColor.CEE),
                    text("hug", Paper.TIP),
                    text("why", Paper.WARN)))),
            page("cpg_connectors", List.of(Category.POWER_GRID), List.of("cpg_double_connector"), List.of(),
                    List.of("embedded_connectors", "utility_poles"),
                    text("double", Paper.NOTE),
                    text("turn", Paper.NOTE),
                    text("why", Paper.STICKY)),
            page("embedded_connectors", List.of(Category.ELECTRO_ENERGETICS, Category.POWER_GRID),
                    List.of("cee_embedded_connector", "cpg_embedded_connector", "cee_large_embedded_panel",
                            "cpg_large_embedded_panel"),
                    List.of(), List.of("cee_connectors", "cpg_connectors"),
                    items("models", "cee_embedded_connector", "cpg_embedded_connector", "cee_large_embedded_panel",
                            "cpg_large_embedded_panel"),
                    text("what", Paper.NOTE),
                    text("panel", Paper.NOTE),
                    text("look", Paper.STICKY),
                    text("wrench", Paper.TIP)),
            page("compact_transformer", List.of(Category.ELECTRO_ENERGETICS), List.of("cee_mini_transformer"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("three_phase_transformers", "transformer_banks", "pole_fittings"),
                    pins("pins", PinColor.POSITIVE, PinColor.CEE),
                    text("ratio", Paper.NOTE),
                    text("limits", Paper.WARN),
                    text("pole", Paper.TIP)),
            page("three_phase_transformers", List.of(Category.ELECTRO_ENERGETICS, Category.EXPERIMENTAL),
                    List.of("cee_style_tri_phase_transformer", "cee_tri_phase_transformer", "cee_tri_phase_transformer_large"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("compact_transformer", "transformer_banks", "inverters"),
                    items("models", "cee_style_tri_phase_transformer", "cee_tri_phase_transformer", "cee_tri_phase_transformer_large"),
                    text("windings", Paper.NOTE),
                    text("ratio", Paper.STICKY),
                    text("limits", Paper.WARN),
                    text("pole", Paper.TIP)),
            topic("cee_mini_transformer", page("transformer_banks", List.of(Category.ELECTRO_ENERGETICS), List.of(),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("compact_transformer", "three_phase_transformers", "inverters"),
                    text("wye", Paper.NOTE),
                    text("delta", Paper.NOTE),
                    text("mixed", Paper.STICKY),
                    text("polarity", Paper.WARN),
                    text("source", Paper.TIP),
                    text("ratio", Paper.WARN))),
            wip(page("inverters", List.of(Category.ELECTRO_ENERGETICS, Category.EXPERIMENTAL),
                    List.of("cee_style_inverter", "cee_inverter"), List.of(Mods.ELECTRO_ENERGETICS),
                    List.of("rectifiers", "three_phase_transformers", "transformer_banks"),
                    wide("wip", Paper.STICKY),
                    items("models", "cee_style_inverter", "cee_inverter"),
                    pins("pins", PinColor.CEE, PinColor.NEGATIVE, PinColor.POSITIVE, PinColor.DATA),
                    text("bridge", Paper.NOTE),
                    text("controls", Paper.NOTE),
                    text("star", Paper.NOTE),
                    text("grid", Paper.STICKY),
                    text("hz", Paper.TIP),
                    text("rectifier", Paper.TIP),
                    text("limits", Paper.WARN),
                    text("approx", Paper.TIP),
                    text("versions", Paper.WARN))),
            wip(page("rectifiers", List.of(Category.ELECTRO_ENERGETICS, Category.INTEROPERABLE, Category.EXPERIMENTAL),
                    List.of("cee_rectifier", "cee_coupling_rectifier"), List.of(Mods.ELECTRO_ENERGETICS),
                    List.of("inverters", "grid_coupler"),
                    wide("wip", Paper.STICKY),
                    items("models", "cee_rectifier", "cee_coupling_rectifier"),
                    text("what", Paper.NOTE),
                    text("bridge", Paper.NOTE),
                    text("output", Paper.NOTE),
                    text("coupling", Paper.STICKY),
                    text("limits", Paper.WARN),
                    text("approx", Paper.TIP),
                    text("versions", Paper.WARN))),
            page("uv_bulb", List.of(Category.POWER_GRID), List.of("uv_light_bulb"),
                    List.of(Mods.POWER_GRID), List.of("ir_bulb", "streetlights"),
                    text("what", Paper.NOTE),
                    text("ward", Paper.STICKY),
                    text("factory", Paper.TIP)),
            page("ir_bulb", List.of(Category.POWER_GRID), List.of("ir_light_bulb"),
                    List.of(Mods.POWER_GRID), List.of("uv_bulb", "streetlights"),
                    text("what", Paper.NOTE),
                    text("ward", Paper.STICKY),
                    text("factory", Paper.TIP)),

            page("pipes_n_physics", List.of(Category.INTEROPERABLE, Category.CLIMATE), List.of(),
                    List.of(Mods.PIPES_N_PHYSICS),
                    List.of("steam_outlet", "steam_hearth", "air_conditioning"),
                    text("steam", Paper.NOTE),
                    text("tanks", Paper.NOTE),
                    text("aircon", Paper.STICKY),
                    text("pumps", Paper.TIP),
                    text("vents", Paper.TIP),
                    text("version", Paper.WARN)),

            page("crn_displays", List.of(Category.INTEROPERABLE, Category.FURNITURE),
                    List.of("createrailwaysnavigator:advanced_display", "createrailwaysnavigator:advanced_display_block", "createrailwaysnavigator:advanced_display_panel", "createrailwaysnavigator:advanced_display_half_panel", "createrailwaysnavigator:advanced_display_slab", "createrailwaysnavigator:advanced_display_sloped", "createrailwaysnavigator:advanced_display_small"),
                    List.of(), List.of("furniture_power", "electric_switches", "power_kits"),
                    items("displays", "createrailwaysnavigator:advanced_display", "createrailwaysnavigator:advanced_display_block", "createrailwaysnavigator:advanced_display_panel", "createrailwaysnavigator:advanced_display_half_panel", "createrailwaysnavigator:advanced_display_slab", "createrailwaysnavigator:advanced_display_sloped", "createrailwaysnavigator:advanced_display_small"),
                    text("trains", Paper.STICKY),
                    text("control", Paper.NOTE),
                    text("board", Paper.NOTE),
                    text("link", Paper.TIP),
                    text("config", Paper.TIP)),

            // --- Climate -------------------------------------------------------------------
            wip(topic("thermostat", page("heating_cooling", List.of(Category.CLIMATE), List.of(), List.of(),
                    List.of("steam_hearth", "air_conditioning", "heat_pump", "thermostat", "water_outlet"),
                    wide("wip", Paper.STICKY),
                    text("hu", Paper.NOTE),
                    text("makers", Paper.NOTE),
                    text("room", Paper.NOTE),
                    text("doors", Paper.NOTE),
                    text("load", Paper.NOTE),
                    text("refresh", Paper.TIP),
                    wide("example", Paper.STICKY),
                    wide("capacity", Paper.STICKY),
                    text("time", Paper.TIP),
                    text("levels", Paper.TIP),
                    text("cooling", Paper.NOTE),
                    text("mods", Paper.TIP)))),
            topic("copycat_pipe_casing", page("plumbing",
                    List.of(Category.CLIMATE, Category.FURNITURE, Category.INTEROPERABLE), List.of(), List.of(),
                    List.of("copycat_pipe_casing", "embedded_valve", "pipes_n_physics", "steam_outlet", "water_outlet"),
                    text("supply", Paper.NOTE),
                    text("embedded", Paper.STICKY),
                    wide("rules", Paper.WARN),
                    text("create", Paper.NOTE),
                    text("refurbished", Paper.NOTE),
                    text("letsdo", Paper.NOTE),
                    text("urban", Paper.NOTE),
                    text("steam", Paper.NOTE),
                    text("chimneys", Paper.TIP),
                    text("valve", Paper.TIP))),
            wip(page("steam_outlet", List.of(Category.CLIMATE), List.of("steam_outlet"), List.of(),
                    List.of("steam_hearth", "air_conditioning", "copycat_pipe_casing", "pipes_n_physics"),
                    wide("wip", Paper.STICKY),
                    text("place", Paper.NOTE),
                    text("valve", Paper.NOTE),
                    text("engines", Paper.STICKY),
                    text("boiler", Paper.TIP))),
            page("copycat_pipe_casing", List.of(Category.CLIMATE), List.of("copycat_pipe_casing"), List.of(),
                    List.of("embedded_valve", "flooring_copycat", "plumbing", "steam_outlet"),
                    text("use", Paper.NOTE),
                    text("dress", Paper.STICKY),
                    text("openings", Paper.WARN),
                    text("wrench", Paper.TIP)),
            page("flooring_copycat", List.of(Category.CLIMATE), List.of("flooring_copycat"), List.of(),
                    List.of("copycat_pipe_casing", "heating_cooling"),
                    text("use", Paper.NOTE),
                    text("halves", Paper.STICKY),
                    text("rooms", Paper.NOTE),
                    text("wrench", Paper.TIP),
                    text("glass", Paper.TIP)),
            icon("copycat_pipe_casing", page("embedded_valve", List.of(Category.CLIMATE), List.of(), List.of(),
                    List.of("copycat_pipe_casing", "plumbing"),
                    text("make", Paper.NOTE),
                    text("use", Paper.NOTE),
                    text("state", Paper.STICKY),
                    text("undo", Paper.TIP))),
            wip(page("steam_hearth", List.of(Category.CLIMATE), List.of("multi_radiator_north"),
                    List.of(), List.of("water_outlet", "steam_outlet", "thermostat", "heating_cooling"),
                    wide("wip", Paper.STICKY),
                    items("parts", "multi_radiator_north", "multi_radiator_south"),
                    text("build", Paper.NOTE),
                    text("pipes", Paper.NOTE),
                    text("room", Paper.STICKY),
                    text("levels", Paper.TIP))),
            wip(page("water_outlet", List.of(Category.CLIMATE), List.of("multi_radiator_south"), List.of(),
                    List.of("steam_hearth", "steam_outlet", "heating_cooling"),
                    wide("wip", Paper.STICKY),
                    text("what", Paper.NOTE),
                    text("pipe", Paper.NOTE),
                    text("valve", Paper.TIP),
                    text("drip", Paper.WARN),
                    text("full", Paper.WARN))),
            wip(page("air_conditioning", List.of(Category.CLIMATE),
                    List.of("aircon_motor_bottom", "cee_aircon_motor_bottom", "aircon_intake", "aircon_venter",
                            "steam_bucket", "hot_air_bucket", "cold_air_bucket"),
                    List.of(), List.of("heat_pump", "thermostat", "steam_hearth", "heating_cooling", "pipes_n_physics"),
                    wide("wip", Paper.STICKY),
                    items("parts", "aircon_motor_bottom", "cee_aircon_motor_bottom", "aircon_intake", "aircon_venter",
                            "duct_heater", "cee_duct_heater"),
                    text("build", Paper.NOTE),
                    text("panel", Paper.NOTE),
                    wide("auto", Paper.STICKY),
                    text("turbo", Paper.TIP),
                    wide("line", Paper.WARN),
                    wide("stack", Paper.NOTE),
                    wide("tiers", Paper.STICKY),
                    text("heating", Paper.NOTE),
                    text("pipes", Paper.WARN),
                    text("shared", Paper.TIP),
                    text("venters", Paper.NOTE),
                    text("voltage", Paper.WARN),
                    items("buckets", "steam_bucket", "hot_air_bucket", "cold_air_bucket"))),
            wip(page("heat_pump", List.of(Category.CLIMATE), List.of("duct_heater", "cee_duct_heater"), List.of(),
                    List.of("air_conditioning", "heating_cooling", "thermostat", "steam_hearth"),
                    wide("wip", Paper.STICKY),
                    text("valve", Paper.NOTE),
                    text("cold", Paper.NOTE),
                    text("defrost", Paper.TIP),
                    text("outdoor", Paper.WARN),
                    items("duct", "duct_heater", "cee_duct_heater"),
                    text("feed", Paper.NOTE),
                    text("limit", Paper.WARN),
                    wide("example", Paper.STICKY),
                    wide("steam", Paper.TIP),
                    text("advice", Paper.STICKY))),
            wip(page("thermostat", List.of(Category.CLIMATE), List.of("thermostat"), List.of(),
                    List.of("heating_cooling", "air_conditioning", "heat_pump", "steam_hearth"),
                    wide("wip", Paper.STICKY),
                    text("what", Paper.NOTE),
                    text("controls", Paper.NOTE),
                    text("room", Paper.STICKY),
                    text("status", Paper.TIP),
                    wide("map", Paper.NOTE),
                    wide("leaks", Paper.WARN),
                    text("team", Paper.NOTE),
                    text("turbo", Paper.TIP),
                    wide("efficiency", Paper.STICKY),
                    text("thermometer", Paper.STICKY),
                    text("ceiling", Paper.TIP),
                    text("computer", Paper.TIP))),

            // --- Furniture / Texel Utopia / Experimental ---------------------------------
            topic("deb_rectifier", page("furniture_power", List.of(Category.FURNITURE), List.of(), List.of(),
                    List.of("power_kits", "refurbished_furniture", "urban_decor"),
                    text("what", Paper.NOTE),
                    text("link", Paper.NOTE),
                    text("rails", Paper.NOTE),
                    text("billing", Paper.STICKY),
                    text("config", Paper.TIP))),
            page("refurbished_furniture", List.of(Category.FURNITURE),
                    List.of("refurbished_furniture:light_fridge", "refurbished_furniture:light_freezer", "refurbished_furniture:light_stove", "refurbished_furniture:light_microwave", "refurbished_furniture:light_toaster", "refurbished_furniture:television", "refurbished_furniture:computer", "refurbished_furniture:light_ceiling_light", "refurbished_furniture:doorbell", "refurbished_furniture:light_lightswitch", "refurbished_furniture:oak_light_ceiling_fan", "refurbished_furniture:light_range_hood", "refurbished_furniture:workbench", "refurbished_furniture:white_kitchen_sink", "refurbished_furniture:white_basin", "refurbished_furniture:white_bath", "refurbished_furniture:white_toilet"),
                    List.of(Mods.REFURBISHED_FURNITURE), List.of("furniture_power", "plumbing", "power_kits", "shared_cookware"),
                    text("grid", Paper.NOTE),
                    items("light", "refurbished_furniture:light_ceiling_light", "refurbished_furniture:television", "refurbished_furniture:computer", "refurbished_furniture:doorbell", "refurbished_furniture:light_lightswitch"),
                    items("heavy", "refurbished_furniture:oak_light_ceiling_fan", "refurbished_furniture:light_range_hood", "refurbished_furniture:workbench", "refurbished_furniture:light_freezer", "refurbished_furniture:light_toaster", "refurbished_furniture:light_microwave", "refurbished_furniture:light_stove"),
                    items("cold", Paper.STICKY, "refurbished_furniture:light_fridge", "refurbished_furniture:light_freezer"),
                    items("water", "refurbished_furniture:white_kitchen_sink", "refurbished_furniture:white_basin", "refurbished_furniture:white_bath", "refurbished_furniture:white_toilet"),
                    text("toilet", Paper.TIP)),
            page("shared_cookware", List.of(Category.FURNITURE),
                    List.of("refurbished_furniture:frying_pan"),
                    List.of(Mods.REFURBISHED_FURNITURE), List.of("refurbished_furniture", "candlelight", "furniture_power", "mod_rules"),
                    text("stove", Paper.NOTE),
                    items("vessels", "farm_and_charm:cooking_pot", "farm_and_charm:roaster", "candlelight:cooking_pot", "candlelight:cooking_pan", "bakery:small_cooking_pot", "meadow:fondue_pot", "herbalbrews:tea_kettle", "farmersdelight:cooking_pot", "farmersdelight:skillet"),
                    items("pan", "farm_and_charm:stove", "candlelight:cobblestone_stove", "herbalbrews:stove", "meadow:stove_tiles", "farmersdelight:stove", "minecraft:campfire", "minecraft:soul_campfire", "minecraft:magma_block"),
                    items("brewery", Paper.STICKY, "brewery:wooden_brewingstation", "brewery:copper_brewingstation", "brewery:netherite_brewingstation"),
                    text("cooktop", Paper.TIP),
                    text("oven", Paper.WARN)),
            topic("refurbished_furniture:light_stove", page("mod_rules", List.of(Category.FURNITURE), List.of(), List.of(),
                    List.of("shared_cookware", "refurbished_furniture", "furniture_power"),
                    wide("intro", Paper.STICKY),
                    text("rf_kitchen", Paper.NOTE),
                    text("rf_more", Paper.NOTE),
                    text("rf_heat", Paper.WARN),
                    text("letsdo", Paper.NOTE),
                    text("farmersdelight", Paper.NOTE),
                    text("check", Paper.TIP))),
            page("urban_decor", List.of(Category.FURNITURE),
                    List.of("urban_decor:washing_machine", "urban_decor:dryer", "urban_decor:dishwasher", "urban_decor:fridge", "urban_decor:freezer", "urban_decor:oven", "urban_decor:microwave", "urban_decor:stove", "urban_decor:stainless_steel_lantern", "urban_decor:floor_lamp", "urban_decor:desk_fan", "urban_decor:speaker", "urban_decor:sink", "urban_decor:faucet", "urban_decor:shower", "urban_decor:bathtub", "urban_decor:toilet", "urban_decor:radiator"),
                    List.of(), List.of("furniture_power", "plumbing", "steam_hearth", "refurbished_furniture"),
                    items("power", "urban_decor:washing_machine", "urban_decor:dryer", "urban_decor:dishwasher", "urban_decor:oven", "urban_decor:stove", "urban_decor:microwave", "urban_decor:fridge", "urban_decor:freezer", "urban_decor:desk_fan", "urban_decor:stainless_steel_lantern", "urban_decor:floor_lamp", "urban_decor:speaker"),
                    items("washer", Paper.STICKY, "urban_decor:washing_machine"),
                    items("dryer", Paper.STICKY, "urban_decor:dryer"),
                    items("dishwasher", Paper.STICKY, "urban_decor:dishwasher"),
                    items("cold", Paper.STICKY, "urban_decor:fridge", "urban_decor:freezer"),
                    items("kitchen", "urban_decor:oven", "urban_decor:microwave", "urban_decor:stove"),
                    items("bathroom", "urban_decor:shower", "urban_decor:bathtub", "urban_decor:toilet", "urban_decor:sink", "urban_decor:faucet"),
                    items("radiator", Paper.TIP, "urban_decor:radiator"),
                    items("extras", Paper.TIP, "urban_decor:desk_fan", "urban_decor:speaker", "urban_decor:stainless_steel_lantern")),
            page("letsdo_furniture", List.of(Category.FURNITURE),
                    List.of("furniture:lamp_white", "furniture:lamp_brown", "furniture:street_lantern_item", "furniture:plated_street_lantern_item", "furniture:gramophone"),
                    List.of(), List.of("furniture_power", "telephones"),
                    items("lamps", "furniture:lamp_white", "furniture:lamp_brown", "furniture:street_lantern_item", "furniture:plated_street_lantern_item"),
                    items("gramophone", "furniture:gramophone"),
                    text("switch", Paper.TIP)),
            page("beachparty", List.of(Category.FURNITURE),
                    List.of("beachparty:radio", "beachparty:mini_fridge"),
                    List.of(), List.of("furniture_power", "microphone", "radio_telephone"),
                    items("radio", "beachparty:radio"),
                    text("antenna", Paper.NOTE),
                    items("fridge", Paper.STICKY, "beachparty:mini_fridge")),
            page("candlelight", List.of(Category.FURNITURE),
                    List.of("candlelight:lamp"),
                    List.of(), List.of("furniture_power"),
                    items("lamp", "candlelight:lamp"),
                    text("switch", Paper.TIP)),
            page("alpine_whispers", List.of(Category.FURNITURE),
                    List.of("alpinewhispers:fairy_lights", "alpinewhispers:arolla_pine_sink", "alpinewhispers:arolla_pine_washbasin", "alpinewhispers:arolla_pine_bathtub"),
                    List.of(), List.of("furniture_power", "plumbing"),
                    items("lights", "alpinewhispers:fairy_lights"),
                    items("water", "alpinewhispers:arolla_pine_sink", "alpinewhispers:arolla_pine_washbasin", "alpinewhispers:arolla_pine_bathtub"),
                    text("tub", Paper.TIP)),
            page("another_furniture", List.of(Category.FURNITURE),
                    List.of("another_furniture:white_lamp", "another_furniture:red_lamp", "another_furniture:yellow_lamp"),
                    List.of(), List.of("furniture_power"),
                    items("lamps", "another_furniture:white_lamp", "another_furniture:red_lamp", "another_furniture:yellow_lamp")),
            page("bibliocraft", List.of(Category.FURNITURE),
                    List.of("bibliocraft:oak_fancy_crafter", "bibliocraft:fancy_gold_lamp", "bibliocraft:fancy_iron_lamp", "bibliocraft:fancy_gold_lantern"),
                    List.of(), List.of("furniture_power"),
                    items("crafter", "bibliocraft:oak_fancy_crafter"),
                    items("lamps", "bibliocraft:fancy_gold_lamp", "bibliocraft:fancy_iron_lamp"),
                    items("lanterns", Paper.TIP, "bibliocraft:fancy_gold_lantern")),
            page("idens_decor", List.of(Category.FURNITURE),
                    List.of("iden_decor:computer", "iden_decor:led_lamp", "iden_decor:light_bulb", "iden_decor:ceiling_lamp", "iden_decor:fluorescent_light_block", "iden_decor:flood_lamp", "iden_decor:floodlight"),
                    List.of(Mods.IDEN_DECOR), List.of("electric_switches", "telephones", "furniture_power"),
                    items("lights", "iden_decor:led_lamp", "iden_decor:light_bulb", "iden_decor:ceiling_lamp", "iden_decor:industrial_red_lamp", "iden_decor:fluorescent_light_block"),
                    items("lamps", "iden_decor:flood_lamp", "iden_decor:floodlight"),
                    items("computer", "iden_decor:computer"),
                    text("phone", Paper.NOTE),
                    text("switches", Paper.TIP)),
            wip(page("vista", List.of(Category.FURNITURE),
                    List.of("vista:television"),
                    List.of(), List.of("furniture_power"),
                    wide("wip", Paper.STICKY),
                    items("tv", "vista:television"),
                    text("redstone", Paper.STICKY),
                    text("wall", Paper.WARN))),
            page("waterframes", List.of(Category.FURNITURE),
                    List.of("waterframes:frame", "waterframes:tv", "waterframes:tv_box", "waterframes:projector", "waterframes:big_tv"),
                    List.of(Mods.REFURBISHED_FURNITURE), List.of("furniture_power", "refurbished_furniture"),
                    items("displays", "waterframes:frame", "waterframes:tv", "waterframes:tv_box", "waterframes:projector", "waterframes:big_tv"),
                    text("compat", Paper.WARN)),
            page("electric_switches", List.of(Category.FURNITURE),
                    List.of("electric_light_switch", "electric_power_switch", "electric_valve_switch", "electric_heavy_button",
                            "electric_gate_button", "electric_heavy_lever", "electric_emergency_lever", "electric_blast_lever",
                            "electric_core_button_control_panel", "electric_core_lever_control_panel"),
                    List.of(Mods.IDEN_DECOR), List.of("power_kits"),
                    text("what", Paper.NOTE),
                    text("use", Paper.STICKY),
                    text("craft", Paper.TIP)),
            page("traffic_light", List.of(Category.TEXEL_UTOPIA), List.of("cee_traffic_signal", "texelutopia:cee_traffic_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("train_signal", "crossing_light", "streetlights"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("power", Paper.NOTE),
                    text("control", Paper.NOTE),
                    text("phases", Paper.STICKY),
                    text("place", Paper.TIP)),
            page("train_signal", List.of(Category.TEXEL_UTOPIA), List.of("cee_flaresley_signal", "texelutopia:cee_flaresley_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("searchlight_signal", "indicator_signal", "crossing_light", "traffic_light"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("lenses", Paper.NOTE),
                    text("aspects", Paper.STICKY),
                    text("modes", Paper.NOTE),
                    text("power", Paper.WARN),
                    text("place", Paper.TIP)),
            page("searchlight_signal", List.of(Category.TEXEL_UTOPIA), List.of("cee_searchsley_signal", "texelutopia:cee_searchsley_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("tps_signal", "train_signal", "indicator_signal", "crossing_light"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("lens", Paper.NOTE),
                    text("aspects", Paper.STICKY),
                    text("modes", Paper.NOTE),
                    text("power", Paper.WARN),
                    text("place", Paper.TIP)),
            page("indicator_signal", List.of(Category.TEXEL_UTOPIA), List.of("cee_topsley_signal", "texelutopia:cee_topsley_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("tps_signal", "train_signal", "searchlight_signal", "crossing_light"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("displays", Paper.NOTE),
                    text("aspects", Paper.STICKY),
                    text("modes", Paper.NOTE),
                    text("power", Paper.WARN),
                    text("place", Paper.TIP)),
            page("tps_signal", List.of(Category.TEXEL_UTOPIA), List.of("cee_tpsley_signal", "texelutopia:cee_tpsley_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("searchlight_signal", "indicator_signal"),
                    text("driving", Paper.WARN),
                    text("settlements", Paper.STICKY),
                    items("pair", "cee_searchsley_signal", "texelutopia:cee_searchsley_signal", "cee_topsley_signal", "texelutopia:cee_topsley_signal"),
                    text("aspects", Paper.NOTE),
                    text("reading", Paper.TIP)),
            page("crossing_light", List.of(Category.TEXEL_UTOPIA), List.of("cee_crossingsley_signal", "texelutopia:cee_crossingsley_signal"),
                    List.of(Mods.ELECTRO_ENERGETICS), List.of("train_signal", "searchlight_signal", "indicator_signal", "traffic_light"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("lamps", Paper.NOTE),
                    text("aspects", Paper.STICKY),
                    text("modes", Paper.NOTE),
                    text("power", Paper.WARN),
                    text("place", Paper.TIP)),
            page("simple_window", List.of(Category.TEXEL_UTOPIA), List.of("texelutopia:simple_window_2x3", "texelutopia:simple_window_3x3", "texelutopia:simple_window_2x3_cottage", "texelutopia:simple_window_3x3_cottage"), List.of(Mods.TEXEL_UTOPIA),
                    List.of("simple_door", "heating_cooling"),
                    text("place", Paper.NOTE),
                    text("wide", Paper.NOTE),
                    text("cottage", Paper.TIP),
                    text("recolour", Paper.STICKY),
                    text("style", Paper.TIP),
                    text("pillars", Paper.NOTE),
                    text("open", Paper.NOTE),
                    text("climate", Paper.TIP)),
            page("simple_door", List.of(Category.TEXEL_UTOPIA), List.of("texelutopia:simple_door_3x4"), List.of(Mods.TEXEL_UTOPIA),
                    List.of("simple_window", "heating_cooling"),
                    text("place", Paper.NOTE),
                    text("recolour", Paper.STICKY),
                    text("leaf", Paper.TIP),
                    text("dye", Paper.TIP),
                    text("style", Paper.TIP),
                    text("open", Paper.NOTE),
                    text("climate", Paper.TIP)),
            page("mini_display_link", List.of(Category.EXPERIMENTAL), List.of("mini_display_link"), List.of(), List.of(),
                    text("what", Paper.NOTE),
                    text("note", Paper.WARN)),

            // --- Computer Energetics -----------------------------------------------------
            page("radio_telephone", List.of(Category.COMPUTER_ENERGETICS), List.of("radio_telephone"),
                    List.of(Mods.ELECTRO_ENERGETICS, Mods.CC_TWEAKED, Mods.CC_CEE_ADDON),
                    List.of("interconnect", "telephones"),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.TAP, PinColor.FEED, PinColor.DATA),
                    text("antennas", Paper.NOTE),
                    text("tuning", Paper.NOTE),
                    text("route", Paper.STICKY),
                    text("air", Paper.WARN),
                    text("chunk", Paper.TIP)),
            advanced(page("interconnect", List.of(Category.COMPUTER_ENERGETICS), List.of("comms_relay"),
                    List.of(Mods.ELECTRO_ENERGETICS, Mods.CC_TWEAKED, Mods.CC_CEE_ADDON),
                    List.of("radio_telephone", "telephones"),
                    wide("advanced", Paper.WARN),
                    text("what", Paper.NOTE),
                    text("controls", Paper.NOTE),
                    text("trunk", Paper.STICKY),
                    text("computer", Paper.TIP))),
            wip(page("microphone", List.of(Category.COMPUTER_ENERGETICS), List.of("microphone"),
                    List.of(Mods.ELECTRO_ENERGETICS, Mods.CC_TWEAKED, Mods.CC_CEE_ADDON), List.of("radio_telephone", "telephones"),
                    wide("wip", Paper.STICKY),
                    pins("pins", PinColor.POSITIVE, PinColor.NEGATIVE, PinColor.DATA),
                    text("hears", Paper.NOTE),
                    text("direct", Paper.STICKY),
                    text("computer", Paper.NOTE),
                    text("music", Paper.WARN),
                    text("near", Paper.WARN),
                    text("speakers", Paper.TIP),
                    text("mute", Paper.TIP))),
            page("radio_goggles", List.of(Category.COMPUTER_ENERGETICS), List.of("radio_goggles"),
                    List.of(Mods.ELECTRO_ENERGETICS, Mods.CC_TWEAKED, Mods.CC_CEE_ADDON), List.of("radio_telephone", "wires"),
                    text("what", Paper.NOTE),
                    text("rings", Paper.STICKY),
                    text("goggles", Paper.TIP)),
            wip(page("radio_bling", List.of(Category.COMPUTER_ENERGETICS), List.of("radio_bling"),
                    List.of(Mods.ELECTRO_ENERGETICS, Mods.CC_TWEAKED, Mods.CC_CEE_ADDON),
                    List.of("beachparty", "power_kits", "radio_goggles"),
                    pins("pins", PinColor.DATA, PinColor.POSITIVE, PinColor.NEGATIVE),
                    text("knobs", Paper.NOTE),
                    text("kit", Paper.STICKY),
                    text("gauge", Paper.TIP))),
            page("settings", List.of(Category.SETTINGS), List.of(), List.of(), List.of("compatibility"),
                    text("file", Paper.NOTE),
                    text("edit", Paper.STICKY),
                    text("when", Paper.WARN),
                    text("server", Paper.TIP),
                    text("apps", Paper.TIP))
    );

    @Nullable
    /** The written pages, then one settings page per {@link CIOConfig} section, in the config's own order. */
    public static final List<Page> PAGES = withSettings(WRITTEN);

    private static List<Page> withSettings(List<Page> written) {
        List<Page> all = new ArrayList<>(written);
        for (UnmodifiableConfig.Entry section : CIOConfig.SPEC.getSpec().entrySet()) {
            Object sectionValue = section.getValue();
            if (!(sectionValue instanceof UnmodifiableConfig options)) {
                continue;
            }
            List<Note> notes = new ArrayList<>();
            for (UnmodifiableConfig.Entry option : options.entrySet()) {
                Object optionValue = option.getValue();
                if (optionValue instanceof ModConfigSpec.ValueSpec spec) {
                    String key = spec.getTranslationKey() != null && spec.getTranslationKey().startsWith(MOD_PREFIX)
                            ? spec.getTranslationKey().substring(MOD_PREFIX.length())
                            : "configuration." + section.getKey() + "." + option.getKey();
                    notes.add(new Note(option.getKey(), NoteKind.CONFIG, Paper.NOTE, false, List.of(),
                            List.of(section.getKey() + "." + option.getKey(), key)));
                }
            }
            if (!notes.isEmpty()) {
                all.add(new Page(CONFIG_PAGE + section.getKey(), List.of(Category.SETTINGS), List.of(), List.of(),
                        List.copyOf(notes), List.of("settings"), Badge.NONE, "createinteroperable:interoperable_manual"));
            }
        }
        return List.copyOf(all);
    }

    private static final String MOD_PREFIX = "createinteroperable.";

    public static Page page(String id) {
        for (Page page : PAGES) {
            if (page.id().equals(id)) {
                return page;
            }
        }
        return null;
    }

    public static List<Page> pagesIn(Category category) {
        // A tab's own pages (listed there first) come first, pages visiting from another tab after.
        return PAGES.stream().filter(p -> p.categories().contains(category))
                .sorted(Comparator.comparing((Page p) -> p.categories().get(0) != category)).toList();
    }

    /** The page that covers {@code itemId} (a registry id string), or null. */
    @Nullable
    public static Page pageForItem(String itemId) {
        for (Page page : PAGES) {
            if (page.items().contains(itemId)) {
                return page;
            }
        }
        return null;
    }

    /** Mod names as players know them (names are not translated). */
    public static String modName(Mods mod) {
        return switch (mod) {
            case POWER_GRID -> "Power Grid";
            case ELECTRO_ENERGETICS -> "Electro Energetics";
            case CC_TWEAKED -> "CC: Tweaked";
            case CC_CEE_ADDON -> "ComputerCraft CEE Addon";
            case PANTOGRAPHS_AND_WIRES -> "Pantographs & Wires";
            case PIPES_N_PHYSICS -> "Pipes n Physics";
            case SIMPLE_VOICE_CHAT -> "Simple Voice Chat";
            case IDEN_DECOR -> "Iden's Decor";
            case REFURBISHED_FURNITURE -> "Refurbished Furniture";
            default -> mod.name();
        };
    }

    /** Every lang key the manual's data needs (the screen's own UI keys are literals in its code). */
    public static List<String> allKeys() {
        List<String> keys = new ArrayList<>();
        for (Category category : Category.values()) {
            keys.add(category.tabKey());
            if (category.section() != null) {
                keys.add(category.blurbKey());
            }
        }
        for (Page page : PAGES) {
            keys.add(page.titleKey());
            keys.add(page.summaryKey());
            for (Note note : page.notes()) {
                keys.add(page.noteTitleKey(note));
                if (note.kind() == NoteKind.BUTTONS) {
                    keys.add(page.noteBodyKey(note));
                    for (int i = 0; i < note.items().size(); i++) {
                        keys.add(page.pinKey(note, i));
                    }
                } else if (note.kind() == NoteKind.PINS) {
                    for (int i = 0; i < note.pins().size(); i++) {
                        keys.add(page.pinKey(note, i));
                    }
                } else if (note.kind() == NoteKind.MODS) {
                    for (int i = 0; i < note.items().size(); i++) {
                        keys.add(page.pinKey(note, i));
                    }
                } else {
                    keys.add(page.noteBodyKey(note));
                }
            }
        }
        return keys;
    }
}
