package com.cio.createinteroperable.manual.client;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CIOItems;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.compat.Mods;
import com.cio.createinteroperable.CIOConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import com.cio.createinteroperable.manual.ManualPages;
import com.cio.createinteroperable.manual.ManualPages.Badge;
import com.cio.createinteroperable.manual.ManualPages.Category;
import com.cio.createinteroperable.manual.ManualPages.Note;
import com.cio.createinteroperable.manual.ManualPages.NoteKind;
import com.cio.createinteroperable.manual.ManualPages.Page;
import com.cio.createinteroperable.ui.client.CreateStyle;
import com.cio.createinteroperable.ui.client.CreativeTabBanners;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The Interoperable Manual, in CIO's Create style (the {@code cio-create-style-ui} skill) and the
 * biggest CIO screen: Create's schedule frame stretched both ways to fit the window (up to
 * {@link #MAX_W} x {@link #MAX_H}).
 *
 * <ul>
 *   <li><b>Header</b>: the title, the category's full name as the tag.</li>
 *   <li><b>Nav bar</b>: folder tabs, one per {@link Category} (Start + the creative tab's sections
 *   that have something in them), each with its banner colour along the top; a Back key at the
 *   right end walks the reading history.</li>
 *   <li><b>Card</b> under the tabs holding the <b>sidebar</b> (search box, then the category's
 *   pages: an Overview first for sections) and the <b>board</b>: a dark panel with the page
 *   pinned on it as a header card and paper notes, two columns when there is room, scrolled with
 *   the wheel, the scrollbar or the arrow keys.</li>
 *   <li><b>Footer</b>: a lamp (green, amber when the page names a mod that isn't installed), where
 *   you are, previous / next keys and the Done tick.</li>
 * </ul>
 * Overview pages show the section's animated creative-tab banner and every item it lists; items
 * that have a page are marked and open it when clicked. Pages and words come from
 * {@link ManualPages}; this class only lays them out. Nothing is sent to the server.
 */
public class ManualScreen extends Screen {
    private static final int MAX_W = 512, MAX_H = 352;
    private static final String OVERVIEW = "overview";
    private static final int TAB_Y = 17, TAB_H = 13, CARD_Y = 30;
    private static final int PAD = 6, GAP = 8, LINE = 10, ROW_H = 18;
    private static final int BOARD = CreateStyle.METER_MID;
    private static final int START_COLOUR = 0xFFCEAD32;
    private static final int SETTINGS_COLOUR = 0xFF7D8FA3;
    /** Text straight on the card grey (sidebar, header card, chosen tab): white, no shadow (white on 0x6F6F6F reads at ~5:1). */
    private static final int ON_CARD = 0xFFFFFFFF;

    // Where the manual was left, kept while the game runs.
    private static Category lastCategory = Category.START;
    private static String lastPage = "welcome";
    private static double lastScroll;
    private static String lastSearch = "";

    @Nullable
    private final String openFor;

    private int ew, eh, l, t;
    private int sbX0, sbX1, listY0, listY1, cX0, cX1, cY0, cY1;
    private int backX, prevX, nextX, keyY;

    private EditBox search;
    private List<Category> categories = List.of();
    private Category category = Category.START;
    private String pageId = "welcome";
    private List<Row> rows = List.of();
    private double sideScroll;
    private double scroll, scrollShown;
    private int contentHeight;
    private final List<Block> blocks = new ArrayList<>();
    private final Deque<Nav> history = new ArrayDeque<>();
    private boolean draggingBar;
    private long lastFrame = Util.getMillis();
    private double bannerMs;

    private record Nav(Category category, String page, double scroll) {
    }

    /** A sidebar entry. {@code colour} = the category stripe shown in search results (0: none). */
    private record Row(Category category, String page, ItemStack icon, Component title, int colour, Badge badge) {
    }

    ManualScreen(@Nullable String openFor) {
        super(Lang.component("manual.title"));
        this.openFor = openFor;
    }

    // --- screen plumbing -------------------------------------------------------------------

    /** No world blur behind CIO panels (user rule). */
    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int fw = Mth.clamp((width - 12) & ~1, CreateStyle.BG_W, MAX_W);
        int fh = Mth.clamp((height - 8) & ~1, CreateStyle.BG_H, MAX_H);
        ew = fw - CreateStyle.BG_W;
        eh = fh - CreateStyle.BG_H;
        l = (width - fw) / 2;
        t = (height - fh) / 2;

        int sbw = Mth.clamp(fw / 4 + 4, 96, 132);
        sbX0 = l + 22;
        sbX1 = sbX0 + sbw;
        listY0 = t + 52;
        listY1 = t + 185 + eh;
        cX0 = sbX1 + 4;
        cX1 = l + 230 + ew;
        cY0 = t + 34;
        cY1 = t + 185 + eh;
        backX = l + 233 + ew - 34;
        keyY = t + CreateStyle.DONE_Y + eh + 1;
        nextX = l + CreateStyle.DONE_X + ew - 22;
        prevX = nextX - 21;

        String keep = search == null ? lastSearch : search.getValue();
        search = new EditBox(font, sbX0 + 16, t + 39, sbw - 22, 10, Lang.component("manual.search_hint"));
        search.setBordered(false);
        search.setMaxLength(40);
        search.setTextColor(CreateStyle.BRIGHT);
        search.setHint(Lang.component("manual.search_hint").withStyle(s -> s.withColor(CreateStyle.DIM)));
        search.setValue(keep);
        search.setResponder(text -> {
            sideScroll = 0;
            rebuildRows();
        });
        addRenderableWidget(search);

        categories = visibleCategories();
        if (blocks.isEmpty()) {
            Page target = openFor == null ? null : ManualPages.pageForItem(openFor);
            if (target != null && visible(target)) {
                category = target.categories().stream().filter(categories::contains).findFirst().orElse(Category.START);
                pageId = target.id();
                search.setValue("");
            } else {
                category = categories.contains(lastCategory) ? lastCategory : Category.START;
                pageId = lastPage;
                scroll = lastScroll;
                scrollShown = scroll;
            }
        }
        rebuildRows();
        if (rowsFor(category).stream().noneMatch(r -> r.page().equals(pageId))) {
            pageId = firstPage(category);
            scroll = scrollShown = 0;
        }
        layout();
        revealSelected();
    }

    @Override
    public void removed() {
        lastCategory = category;
        lastPage = pageId;
        lastScroll = scroll;
        lastSearch = search == null ? "" : search.getValue();
        super.removed();
    }

    // --- what is shown ---------------------------------------------------------------------------

    @Nullable
    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) {
            return null;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(rl);
        return item.orElse(null);
    }

    private static ItemStack stack(@Nullable String id) {
        Item item = id == null ? null : item(id);
        return item == null ? new ItemStack(CIOItems.INTEROPERABLE_MANUAL.get()) : new ItemStack(item);
    }

    /** A page's icon: a topic's own icon, else its first item that is installed (twin CPG / CEE pages), else the manual. */
    private static ItemStack icon(Page page) {
        if (page.icon() != null && item(page.icon()) != null) {
            return stack(page.icon());
        }
        for (String id : page.items()) {
            if (item(id) != null) {
                return stack(id);
            }
        }
        return stack(null);
    }

    /** A page shows when it covers nothing in particular, or at least one of its items exists. */
    private static boolean visible(Page page) {
        if (ManualPages.NEEDS_ALL_REQUIRES.contains(page.id()) && !page.requires().stream().allMatch(m -> m.present())) {
            return false;
        }
        return page.items().isEmpty() || page.items().stream().anyMatch(i -> item(i) != null);
    }

    private static List<Category> visibleCategories() {
        List<Category> out = new ArrayList<>();
        for (Category c : Category.values()) {
            if (c.section() == null || !CIOCreativeTab.itemsIn(c.section()).isEmpty()
                    || ManualPages.pagesIn(c).stream().anyMatch(ManualScreen::visible)) {
                out.add(c);
            }
        }
        return out;
    }

    private static int colour(Category c) {
        if (c == Category.SETTINGS) {
            return SETTINGS_COLOUR;
        }
        return c.section() == null ? START_COLOUR : CreativeTabBanners.background(c.section()) | 0xFF000000;
    }

    private static Component categoryTitle(Category c) {
        if (c == Category.SETTINGS) {
            return Lang.component("manual.category.settings.title");
        }
        return c.section() == null ? Lang.component("manual.category.start.title") : CreativeTabBanners.title(c.section());
    }

    private List<Row> rowsFor(Category c) {
        List<Row> out = new ArrayList<>();
        if (c.section() != null) {
            List<ItemStack> items = CIOCreativeTab.itemsIn(c.section());
            out.add(new Row(c, OVERVIEW, items.isEmpty() ? stack(null) : items.get(0), Lang.component("manual.overview"), 0, Badge.NONE));
        }
        for (Page page : ManualPages.pagesIn(c)) {
            if (visible(page)) {
                out.add(new Row(c, page.id(), icon(page), Lang.component(page.titleKey()), 0, page.badge()));
            }
        }
        return out;
    }

    private String firstPage(Category c) {
        List<Row> r = rowsFor(c);
        return r.isEmpty() ? "welcome" : r.get(0).page();
    }

    private boolean searching() {
        return search != null && !search.getValue().isBlank();
    }

    private void rebuildRows() {
        if (!searching()) {
            rows = rowsFor(category);
            return;
        }
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        List<Row> found = new ArrayList<>();
        for (Page page : ManualPages.PAGES) {
            if (!visible(page) || !matches(page, q)) {
                continue;
            }
            Category c = page.categories().contains(category) ? category
                    : page.categories().stream().filter(categories::contains).findFirst().orElse(page.categories().get(0));
            found.add(new Row(c, page.id(), icon(page), Lang.component(page.titleKey()), colour(c), page.badge()));
        }
        rows = found;
    }

    private static boolean matches(Page page, String q) {
        StringBuilder text = new StringBuilder(Lang.component(page.titleKey()).getString()).append(' ')
                .append(Lang.component(page.summaryKey()).getString());
        for (Note note : page.notes()) {
            text.append(' ').append(Lang.component(page.noteTitleKey(note)).getString());
            if (note.kind() == NoteKind.PINS || note.kind() == NoteKind.MODS) {
                int rows = note.kind() == NoteKind.PINS ? note.pins().size() : note.items().size();
                for (int i = 0; i < rows; i++) {
                    text.append(' ').append(Lang.component(page.pinKey(note, i)).getString());
                }
            } else {
                text.append(' ').append(Lang.component(page.noteBodyKey(note)).getString());
            }
        }
        for (String id : page.items()) {
            Item item = item(id);
            if (item != null) {
                text.append(' ').append(new ItemStack(item).getHoverName().getString());
            }
        }
        return text.toString().toLowerCase(Locale.ROOT).contains(q);
    }

    // --- navigation --------------------------------------------------------------------------------

    private void go(Category c, String page) {
        if (c == category && page.equals(pageId)) {
            return;
        }
        history.push(new Nav(category, pageId, scroll));
        while (history.size() > 32) {
            history.removeLast();
        }
        show(c, page, 0);
    }

    private void show(Category c, String page, double at) {
        boolean newCategory = c != category;
        category = c;
        pageId = page;
        scroll = scrollShown = at;
        if (newCategory && !searching()) {
            sideScroll = 0;
        }
        rebuildRows();
        layout();
        revealSelected();
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f));
    }

    private void back() {
        if (history.isEmpty()) {
            return;
        }
        Nav nav = history.pop();
        show(nav.category(), nav.page(), nav.scroll());
    }

    /** The next or previous entry of the sidebar list ({@code step} +1 / -1). */
    private void turn(int step) {
        List<Row> list = rows;
        int at = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).page().equals(pageId)) {
                at = i;
            }
        }
        int to = at + step;
        if (to >= 0 && to < list.size()) {
            go(list.get(to).category(), list.get(to).page());
        }
    }

    private int selectedRow() {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).page().equals(pageId)) {
                return i;
            }
        }
        return -1;
    }

    private void revealSelected() {
        int i = selectedRow();
        if (i < 0) {
            return;
        }
        int view = listY1 - listY0;
        if (i * ROW_H < sideScroll) {
            sideScroll = i * ROW_H;
        } else if ((i + 1) * ROW_H > sideScroll + view) {
            sideScroll = (i + 1) * ROW_H - view;
        }
    }

    private void openItemPage(Page page) {
        Category c = page.categories().contains(category) ? category
                : page.categories().stream().filter(categories::contains).findFirst().orElse(page.categories().get(0));
        go(c, page.id());
    }

    // --- layout ------------------------------------------------------------------------------------

    private int innerW() {
        return cX1 - cX0 - 2 * PAD - 5;
    }

    private int viewH() {
        return cY1 - cY0 - 2;
    }

    private double maxScroll() {
        return Math.max(0, contentHeight - viewH());
    }

    /** Lays the current page out as blocks: wide ones across, the rest in the shorter of two columns. */
    private void layout() {
        blocks.clear();
        int w = innerW();
        Page page = ManualPages.page(pageId);
        if (OVERVIEW.equals(pageId) && category.section() != null) {
            CIOCreativeTab.Section section = category.section();
            blocks.add(new BannerBlock(section));
            List<ItemStack> items = CIOCreativeTab.itemsIn(section);
            blocks.add(new HeaderBlock(items.isEmpty() ? stack(null) : items.get(0), CreativeTabBanners.title(section),
                    Lang.component(category.blurbKey()), List.of(), Badge.NONE));
            blocks.add(new GridBlock(items));
            if (ManualPages.pagesIn(category).stream().noneMatch(ManualScreen::visible)) {
                blocks.add(new NoteBlock(CreateStyle.Paper.STICKY, Lang.component("manual.coming_soon.title"),
                        Lang.component("manual.coming_soon.body").getString(), true, 7));
            }
        } else if (page != null) {
            blocks.add(new HeaderBlock(icon(page), Lang.component(page.titleKey()),
                    Lang.component(page.summaryKey()), page.requires(), page.badge()));
            int seed = page.id().hashCode();
            if (page.categories().contains(Category.SETTINGS)) {
                blocks.add(new SettingsKeyBlock());
            }
            for (Note note : page.notes()) {
                CreateStyle.Paper paper = CreateStyle.Paper.valueOf(note.paper().name());
                Component title = Lang.component(page.noteTitleKey(note));
                seed++;
                switch (note.kind()) {
                    case TEXT -> blocks.add(new NoteBlock(paper, title, Lang.component(page.noteBodyKey(note)).getString(),
                            note.wide(), seed));
                    case CONFIG -> blocks.add(new ConfigBlock(note, title,
                            Lang.component(page.noteBodyKey(note)).getString(), seed));
                    case VALUES -> blocks.add(new ValuesBlock(paper, title,
                            Lang.component(page.noteBodyKey(note)).getString(), note.items().get(0), seed));
                    case BUTTONS -> {
                        List<Component> labels = new ArrayList<>();
                        for (int i = 0; i < note.items().size(); i++) {
                            labels.add(Lang.component(page.pinKey(note, i)));
                        }
                        blocks.add(new ButtonsBlock(paper, title, Lang.component(page.noteBodyKey(note)).getString(),
                                note.items(), labels, seed));
                    }
                    case FLAG -> blocks.add(new FlagBlock(note.id(), title,
                            Lang.component(page.noteBodyKey(note)).getString(), seed));
                    case MODS -> {
                        List<Component> labels = new ArrayList<>();
                        for (int i = 0; i < note.items().size(); i++) {
                            labels.add(Lang.component(page.pinKey(note, i)));
                        }
                        blocks.add(new ModsBlock(title, note.items(), labels, seed));
                    }
                    case PINS -> {
                        List<Component> labels = new ArrayList<>();
                        for (int i = 0; i < note.pins().size(); i++) {
                            labels.add(Lang.component(page.pinKey(note, i)));
                        }
                        blocks.add(new PinsBlock(title, note.pins(), labels, note.wide(), seed));
                    }
                    case ITEMS -> blocks.add(new ItemsBlock(paper, title, note.items(),
                            Lang.component(page.noteBodyKey(note)).getString(), page, seed));
                }
            }
            List<Page> related = page.related().stream().map(ManualPages::page)
                    .filter(p -> p != null && visible(p)).toList();
            if (!related.isEmpty()) {
                blocks.add(new LinksBlock(related));
            }
        }

        boolean twoColumns = w >= 270;
        int colW = twoColumns ? (w - GAP) / 2 : w;
        int[] colY = {0, 0};
        for (Block b : blocks) {
            boolean across = !twoColumns || b.wide;
            int bw = across ? w : colW;
            b.measure(bw);
            if (across) {
                int y = Math.max(colY[0], colY[1]);
                b.place(cX0 + PAD, y);
                colY[0] = colY[1] = y + b.h + b.spacing();
            } else {
                int col = colY[1] < colY[0] ? 1 : 0;
                b.place(cX0 + PAD + col * (colW + GAP), colY[col]);
                colY[col] += b.h + b.spacing();
            }
        }
        contentHeight = Math.max(colY[0], colY[1]) + PAD;
        scroll = Mth.clamp(scroll, 0, maxScroll());
        scrollShown = Mth.clamp(scrollShown, 0, maxScroll());
    }

    // --- drawing -----------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        super.renderBackground(g, mx, my, partialTick);
        long now = Util.getMillis();
        long elapsed = Math.min(now - lastFrame, 250L);
        lastFrame = now;
        scrollShown += (scroll - scrollShown) * Math.min(1.0, elapsed / 60.0);
        if (Math.abs(scroll - scrollShown) < 0.3) {
            scrollShown = scroll;
        }

        CreateStyle.frame(g, l, t, ew, eh);
        CreateStyle.header(g, font, l, t, ew, CreateStyle.Header.SLATE, title,
                searching() ? Lang.component("manual.results").getString() : categoryTitle(category).getString());

        // The card first, then the tabs standing on it.
        CreateStyle.card(g, l + 18, t + CARD_Y, 216 + ew, 158 + eh);
        drawTabs(g, mx, my);
        drawBack(g, mx, my);
        drawSidebar(g, mx, my);
        drawBoard(g, mx, my, elapsed);
        drawFooter(g, mx, my);
    }

    private int tabX0() {
        return l + 20;
    }

    private int tabW() {
        int room = backX - 3 - tabX0();
        return Math.max(16, (room - (categories.size() - 1) * CreateStyle.TAB_GAP) / Math.max(1, categories.size()));
    }

    private void drawTabs(GuiGraphics g, int mx, int my) {
        String[] labels = new String[categories.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Lang.component(categories.get(i).tabKey()).getString();
        }
        int selected = searching() ? -1 : categories.indexOf(category);
        int tw = tabW();
        CreateStyle.tabs(g, font, tabX0(), t + TAB_Y, tw, TAB_H, labels, selected, mx, my, ON_CARD, false);
        for (int i = 0; i < labels.length; i++) {
            int tx = tabX0() + i * (tw + CreateStyle.TAB_GAP);
            boolean chosen = i == selected;
            int y = t + TAB_Y + (chosen ? 1 : 2);
            g.fill(tx + 2, y, tx + tw - 2, y + 2, chosen ? colour(categories.get(i)) : CreateStyle.mix(colour(categories.get(i)), 0xFF7A7A7E, 0.45f));
        }
    }

    private void drawBack(GuiGraphics g, int mx, int my) {
        boolean can = !history.isEmpty();
        boolean hover = can && CreateStyle.in(mx, my, backX, t + TAB_Y, 34, TAB_H);
        CreateStyle.key(g, font, backX, t + TAB_Y, 34, TAB_H, "", !can, hover, 0);
        int ink = can ? CreateStyle.TEXT_DARK : 0xFF8A8A8E;
        CreateStyle.arrow(g, backX + 7, t + TAB_Y + 6, 3, -1, ink);
        CreateStyle.fitLeft(g, font, Lang.component("manual.back").getString(), backX + 11, t + TAB_Y + 3, 21, ink, false);
    }

    /**
     * Draws a page's tag as a small pill whose right edge is {@code x1}, text top at {@code y}; returns its width.
     * Short ("WIP", "Topic") at 0.75 scale in the sidebar, long ("Work in progress") full size on the header card.
     */
    private int badge(GuiGraphics g, Badge badge, boolean full, int x1, int y) {
        Component label = switch (badge) {
            case WIP -> Lang.component(full ? "manual.badge.wip.long" : "manual.badge.wip");
            case TOPIC -> Lang.component(full ? "manual.badge.topic.long" : "manual.badge.topic");
            case ADVANCED -> Lang.component(full ? "manual.badge.advanced.long" : "manual.badge.advanced");
            case NONE -> Component.empty();
        };
        int fill = badge == Badge.WIP ? 0xFFE3A83A : badge == Badge.ADVANCED ? 0xFF9A4A9E : 0xFF4F7FB0;
        int ink = badge == Badge.WIP ? 0xFF3A2A08 : 0xFFFFFFFF;
        float scale = full ? 1f : 0.75f;
        int tw = Math.round(font.width(label) * scale);
        int th = Math.round(8 * scale);
        int w = tw + 6;
        int x0 = x1 - w;
        g.fill(x0, y - 2, x1, y + th + 1, CreateStyle.mix(fill, 0xFF000000, 0.35f));
        g.fill(x0 + 1, y - 1, x1 - 1, y + th, fill);
        g.pose().pushPose();
        g.pose().translate(x0 + 3, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, label, 0, 0, ink, false);
        g.pose().popPose();
        return w;
    }

    private void drawSidebar(GuiGraphics g, int mx, int my) {
        // Search box: a dark window with a magnifier.
        CreateStyle.sunken(g, sbX0, t + 34, sbX1, t + 49);
        int gx = sbX0 + 5, gy = t + 37;
        g.renderOutline(gx, gy, 6, 6, search.isFocused() ? CreateStyle.BRIGHT : CreateStyle.CAPTION);
        g.fill(gx + 5, gy + 5, gx + 7, gy + 7, search.isFocused() ? CreateStyle.BRIGHT : CreateStyle.CAPTION);
        g.fill(gx + 7, gy + 7, gx + 9, gy + 9, search.isFocused() ? CreateStyle.BRIGHT : CreateStyle.CAPTION);

        int view = listY1 - listY0;
        sideScroll = Mth.clamp(sideScroll, 0, Math.max(0, rows.size() * ROW_H - view));
        g.enableScissor(sbX0, listY0, sbX1, listY1);
        int y = listY0 - (int) sideScroll;
        for (Row row : rows) {
            boolean selected = row.page().equals(pageId) && row.category() == category;
            boolean hover = CreateStyle.in(mx, my, sbX0, y, sbX1 - sbX0, ROW_H) && my >= listY0 && my < listY1;
            if (selected) {
                CreateStyle.key(g, font, sbX0, y, sbX1 - sbX0 - 4, ROW_H - 1, "", false, hover, 0);
                g.fill(sbX0 + 1, y + 1, sbX0 + 3, y + ROW_H - 2, colour(row.category()));
            } else if (hover) {
                g.fill(sbX0, y, sbX1 - 4, y + ROW_H - 1, 0x22000000);
            }
            if (row.colour() != 0 && !selected) {
                g.fill(sbX0 + 1, y + 2, sbX0 + 3, y + ROW_H - 3, row.colour());
            }
            g.renderItem(row.icon(), sbX0 + 4, y + 1);
            int room = sbX1 - sbX0 - 30;
            if (row.badge() != Badge.NONE) {
                room -= badge(g, row.badge(), false, sbX1 - 7, y + 5) + 3;
            }
            // The chosen row is a cream key (dark ink); the others sit on the card grey (white).
            CreateStyle.fitLeft(g, font, row.title().getString(), sbX0 + 23, y + 5, room,
                    selected ? CreateStyle.TEXT_DARK : ON_CARD, false);
            y += ROW_H;
        }
        if (rows.isEmpty() && searching()) {
            List<FormattedCharSequence> lines = font.split(Lang.component("manual.no_results"), sbX1 - sbX0 - 8);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), sbX0 + 4, listY0 + 4 + i * LINE, ON_CARD, false);
            }
        }
        g.disableScissor();
        if (rows.size() * ROW_H > view) {
            boolean hover = CreateStyle.in(mx, my, sbX1 - 3, listY0, 3, view);
            CreateStyle.scrollbar(g, sbX1 - 3, listY0, listY1, sideScroll, view, rows.size() * ROW_H, hover);
        }
    }

    private int scrollPx() {
        return (int) Math.round(scrollShown);
    }

    private boolean overBoard(double mx, double my) {
        return CreateStyle.in(mx, my, cX0 + 1, cY0 + 1, cX1 - cX0 - 2, cY1 - cY0 - 2);
    }

    private void drawBoard(GuiGraphics g, int mx, int my, long elapsed) {
        CreateStyle.sunken(g, cX0, cY0, cX1, cY1);
        boolean inside = overBoard(mx, my);
        int cmx = mx, cmy = my + scrollPx() - (cY0 + PAD);
        g.enableScissor(cX0 + 1, cY0 + 1, cX1 - 1, cY1 - 1);
        g.pose().pushPose();
        g.pose().translate(0, cY0 + PAD - scrollPx(), 0);
        for (Block b : blocks) {
            if (b.y + b.h < scrollPx() - 4 || b.y > scrollPx() + viewH() + 4) {
                continue;
            }
            boolean hover = inside && b.contains(cmx, cmy);
            b.draw(g, inside ? cmx : -1000, inside ? cmy : -1000, hover, elapsed);
        }
        g.pose().popPose();
        g.disableScissor();
        if (maxScroll() > 0) {
            boolean hover = draggingBar || CreateStyle.in(mx, my, cX1 - 5, cY0 + 1, 4, cY1 - cY0 - 2);
            CreateStyle.scrollbar(g, cX1 - 5, cY0 + 2, cY1 - 2, scrollShown, viewH(), contentHeight, hover);
        }
    }

    private void drawFooter(GuiGraphics g, int mx, int my) {
        Page page = ManualPages.page(pageId);
        List<String> missing = new ArrayList<>();
        if (page != null) {
            for (Mods mod : page.requires()) {
                if (!mod.present()) {
                    missing.add(ManualPages.modName(mod));
                }
            }
        }
        int lamp = missing.isEmpty() ? CreateStyle.LAMP_GREEN : CreateStyle.LAMP_AMBER;
        CreateStyle.footer(g, font, l, t, ew, eh, lamp, footerLine(missing), prevX - l - 4, mx, my);
        int at = selectedRow();
        boolean canPrev = at > 0, canNext = at >= 0 && at < rows.size() - 1;
        boolean hp = canPrev && CreateStyle.in(mx, my, prevX, keyY, 20, 16);
        boolean hn = canNext && CreateStyle.in(mx, my, nextX, keyY, 20, 16);
        CreateStyle.key(g, font, prevX, keyY, 20, 16, "", !canPrev, hp, 0);
        CreateStyle.key(g, font, nextX, keyY, 20, 16, "", !canNext, hn, 0);
        CreateStyle.arrow(g, prevX + 10, keyY + 7, 4, -1, canPrev ? CreateStyle.TEXT_DARK : 0xFF8A8A8E);
        CreateStyle.arrow(g, nextX + 10, keyY + 7, 4, 1, canNext ? CreateStyle.TEXT_DARK : 0xFF8A8A8E);
    }

    private Component footerLine(List<String> missing) {
        if (searching()) {
            return rows.isEmpty() ? Lang.component("manual.no_results")
                    : Lang.component("manual.footer.search", rows.size(), search.getValue().trim());
        }
        if (!missing.isEmpty()) {
            return Lang.component("manual.footer.missing", String.join(", ", missing));
        }
        if (OVERVIEW.equals(pageId)) {
            return Lang.component("manual.footer.overview");
        }
        return Lang.component("manual.footer.page", selectedRow() + 1, rows.size(), categoryTitle(category).getString());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        List<Component> tip = tooltipAt(mx, my);
        if (!tip.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (Component c : tip) {
                lines.addAll(font.split(c, 220));
            }
            g.renderTooltip(font, lines, mx, my);
            g.pose().popPose();
        }
    }

    private List<Component> tooltipAt(int mx, int my) {
        int tw = tabW();
        int tab = CreateStyle.tabAt(tabX0(), t + TAB_Y, tw, TAB_H, categories.size(), mx, my);
        if (tab >= 0) {
            return List.of(categoryTitle(categories.get(tab)));
        }
        if (!history.isEmpty() && CreateStyle.in(mx, my, backX, t + TAB_Y, 34, TAB_H)) {
            return List.of(Lang.component("manual.back_tooltip"));
        }
        if (CreateStyle.in(mx, my, prevX, keyY, 20, 16)) {
            return List.of(Lang.component("manual.prev"));
        }
        if (CreateStyle.in(mx, my, nextX, keyY, 20, 16)) {
            return List.of(Lang.component("manual.next"));
        }
        if (overBoard(mx, my)) {
            int cmx = mx, cmy = my + scrollPx() - (cY0 + PAD);
            for (Block b : blocks) {
                if (b.contains(cmx, cmy)) {
                    return b.tooltip(cmx, cmy);
                }
            }
        }
        return List.of();
    }

    // --- input -------------------------------------------------------------------------------------

    private void clickSound() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.4f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_4) {
            back();
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (search.isFocused() && !CreateStyle.in(mx, my, sbX0, t + 34, sbX1 - sbX0, 15)) {
            search.setFocused(false);
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (CreateStyle.in(mx, my, sbX0, t + 34, sbX1 - sbX0, 15)) {
            setFocused(search);
            search.setFocused(true);
            return true;
        }
        if (CreateStyle.overDone(mx, my, l, t, ew, eh)) {
            clickSound();
            onClose();
            return true;
        }
        int tab = CreateStyle.tabAt(tabX0(), t + TAB_Y, tabW(), TAB_H, categories.size(), mx, my);
        if (tab >= 0) {
            Category c = categories.get(tab);
            if (c != category || searching()) {
                search.setValue("");
                go(c, firstPage(c));
            }
            return true;
        }
        if (CreateStyle.in(mx, my, backX, t + TAB_Y, 34, TAB_H)) {
            back();
            return true;
        }
        if (CreateStyle.in(mx, my, prevX, keyY, 20, 16)) {
            turn(-1);
            return true;
        }
        if (CreateStyle.in(mx, my, nextX, keyY, 20, 16)) {
            turn(1);
            return true;
        }
        if (CreateStyle.in(mx, my, sbX0, listY0, sbX1 - sbX0, listY1 - listY0)) {
            int i = (int) ((my - listY0 + sideScroll) / ROW_H);
            if (i >= 0 && i < rows.size()) {
                Row row = rows.get(i);
                go(row.category(), row.page());
            }
            return true;
        }
        if (maxScroll() > 0 && CreateStyle.in(mx, my, cX1 - 6, cY0 + 1, 5, cY1 - cY0 - 2)) {
            draggingBar = true;
            dragScrollbar(my);
            return true;
        }
        if (overBoard(mx, my)) {
            int cmx = (int) mx, cmy = (int) my + scrollPx() - (cY0 + PAD);
            for (Block b : blocks) {
                if (b.contains(cmx, cmy) && b.click(cmx, cmy)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void dragScrollbar(double my) {
        double f = (my - cY0 - 2) / (double) (cY1 - cY0 - 4);
        scroll = Mth.clamp(f * contentHeight - viewH() / 2.0, 0, maxScroll());
        scrollShown = scroll;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingBar) {
            dragScrollbar(my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingBar = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (CreateStyle.in(mx, my, sbX0, listY0, sbX1 - sbX0, listY1 - listY0)) {
            sideScroll -= scrollY * ROW_H;
            return true;
        }
        scroll = Mth.clamp(scroll - scrollY * 24, 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (search.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (!rows.isEmpty()) {
                    go(rows.get(0).category(), rows.get(0).page());
                }
                search.setFocused(false);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                search.setFocused(false);
                return true;
            }
            return search.keyPressed(key, scanCode, modifiers) || search.canConsumeInput();
        }
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> turn(-1);
            case GLFW.GLFW_KEY_RIGHT -> turn(1);
            case GLFW.GLFW_KEY_UP -> scroll = Mth.clamp(scroll - 20, 0, maxScroll());
            case GLFW.GLFW_KEY_DOWN -> scroll = Mth.clamp(scroll + 20, 0, maxScroll());
            case GLFW.GLFW_KEY_PAGE_UP -> scroll = Mth.clamp(scroll - viewH() + 20, 0, maxScroll());
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll = Mth.clamp(scroll + viewH() - 20, 0, maxScroll());
            case GLFW.GLFW_KEY_HOME -> scroll = 0;
            case GLFW.GLFW_KEY_END -> scroll = maxScroll();
            case GLFW.GLFW_KEY_BACKSPACE -> back();
            case GLFW.GLFW_KEY_F -> {
                if (hasControlDown()) {
                    setFocused(search);
                    search.setFocused(true);
                } else {
                    return super.keyPressed(key, scanCode, modifiers);
                }
            }
            default -> {
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
        return true;
    }

    // --- text helpers ------------------------------------------------------------------------------

    /** {@code _words_} in {@code accent}, the rest left for the draw call's ink. */
    private static MutableComponent marked(String text, int accent) {
        MutableComponent out = Component.empty();
        String[] parts = text.split("_", -1);
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            MutableComponent part = Component.literal(parts[i]);
            if (i % 2 == 1) {
                part = part.withStyle(Style.EMPTY.withColor(accent));
            }
            out.append(part);
        }
        return out;
    }

    /** One wrapped line of a note: its text, whether it starts a bullet, whether it sits in a bullet, the gap above. */
    private record Line(FormattedCharSequence text, boolean bulletStart, boolean inBullet, int gapAbove) {
    }

    /** Paragraphs on {@code \n}; {@code "- "} starts a bullet; a plain paragraph after another gets a blank ruled line above. */
    private List<Line> wrap(String body, int width, int accent) {
        List<Line> out = new ArrayList<>();
        boolean first = true;
        for (String raw : body.split("\n")) {
            String para = raw.strip();
            if (para.isEmpty()) {
                continue;
            }
            boolean bullet = para.startsWith("- ");
            String text = bullet ? para.substring(2) : para;
            List<FormattedCharSequence> seqs = font.split(marked(text, accent), bullet ? width - 8 : width);
            int gap = first || bullet ? 0 : LINE;
            for (int k = 0; k < seqs.size(); k++) {
                out.add(new Line(seqs.get(k), bullet && k == 0, bullet, k == 0 ? gap : 0));
            }
            first = false;
        }
        return out;
    }

    private static int linesHeight(List<Line> lines) {
        int h = 0;
        for (Line line : lines) {
            h += line.gapAbove() + LINE;
        }
        return h;
    }

    private void drawLines(GuiGraphics g, List<Line> lines, int x, int y, int ink) {
        for (Line line : lines) {
            y += line.gapAbove();
            if (line.bulletStart()) {
                g.fill(x + 1, y + 3, x + 4, y + 6, ink);
            }
            g.drawString(font, line.text(), line.inBullet() ? x + 8 : x, y, ink, false);
            y += LINE;
        }
    }

    // --- blocks ------------------------------------------------------------------------------------

    /** One thing on the board, in board coordinates (x absolute, y from the board's top). */
    private abstract class Block {
        int x, y, w, h;
        final boolean wide;

        Block(boolean wide) {
            this.wide = wide;
        }

        abstract void measure(int width);

        void place(int x, int y) {
            this.x = x;
            this.y = y;
        }

        int spacing() {
            return 8;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        abstract void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed);

        boolean click(int mx, int my) {
            return false;
        }

        List<Component> tooltip(int mx, int my) {
            return List.of();
        }
    }

    /** The page's label card: icon, title, summary and the mods it needs with a lamp each. */
    private class HeaderBlock extends Block {
        private final ItemStack icon;
        private final Component title;
        private final Component summary;
        private final List<Mods> requires;
        private final Badge badge;
        private List<FormattedCharSequence> lines = List.of();

        HeaderBlock(ItemStack icon, Component title, Component summary, List<Mods> requires, Badge badge) {
            super(true);
            this.icon = icon;
            this.title = title;
            this.summary = summary;
            this.requires = requires;
            this.badge = badge;
        }

        @Override
        void measure(int width) {
            w = width;
            lines = font.split(summary, width - 52);
            int text = 18 + lines.size() * LINE + (requires.isEmpty() ? 0 : 14);
            h = Math.max(46, text + 8);
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.card(g, x, y, w, h);
            CreateStyle.sunken(g, x + 5, y + 5, x + 41, y + 41);
            g.pose().pushPose();
            g.pose().translate(x + 7, y + 7, 0);
            g.pose().scale(2f, 2f, 1f);
            g.renderItem(icon, 0, 0);
            g.pose().popPose();
            MutableComponent bold = title.copy().withStyle(ChatFormatting.BOLD);
            int room = w - 52;
            if (badge != Badge.NONE) {
                room -= badge(g, badge, true, x + w - 6, y + 7) + 4;
            }
            float scale = font.width(bold) > room ? room / (float) font.width(bold) : 1f;
            g.pose().pushPose();
            g.pose().translate(x + 47, y + 7, 0);
            g.pose().scale(scale, scale, 1f);
            g.drawString(font, bold, 0, 0, ON_CARD, false);
            g.pose().popPose();
            g.fill(x + 47, y + 17, x + w - 6, y + 18, 0x60FFFFFF);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), x + 47, y + 21 + i * LINE, ON_CARD, false);
            }
            if (!requires.isEmpty()) {
                int cy = y + 21 + lines.size() * LINE + 2;
                String needs = Lang.component("manual.needs").getString();
                g.drawString(font, needs, x + 47, cy, ON_CARD, false);
                int cx = x + 47 + font.width(needs) + 5;
                for (Mods mod : requires) {
                    String name = ManualPages.modName(mod);
                    int cw = font.width(name) + 14;
                    if (cx + cw > x + w - 4) {
                        break;
                    }
                    CreateStyle.lamp(g, cx + 1, cy + 1, 5, mod.present() ? CreateStyle.LAMP_GREEN : CreateStyle.LAMP_RED, true);
                    g.drawString(font, name, cx + 10, cy, ON_CARD, false);
                    cx += cw + 4;
                }
            }
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            if (requires.isEmpty() || my < y + 21 + lines.size() * LINE) {
                return List.of();
            }
            List<Component> tip = new ArrayList<>();
            for (Mods mod : requires) {
                tip.add(Component.literal(ManualPages.modName(mod) + ": ")
                        .append(Lang.component(mod.present() ? "manual.installed" : "manual.not_installed"))
                        .withStyle(mod.present() ? ChatFormatting.GREEN : ChatFormatting.RED));
            }
            return tip;
        }
    }

    /** A paper note: title, then wrapped body text. */
    private class NoteBlock extends Block {
        private final CreateStyle.Paper paper;
        private final Component title;
        private final String body;
        private final int seed;
        private List<Line> lines = List.of();

        NoteBlock(CreateStyle.Paper paper, Component title, String body, boolean wide, int seed) {
            super(wide);
            this.paper = paper;
            this.title = title;
            this.body = body;
            this.seed = seed;
        }

        int titleY() {
            return paper == CreateStyle.Paper.WARN ? 12 : 10;
        }

        @Override
        void measure(int width) {
            w = width;
            lines = wrap(body, width - 14, paper.accent);
            h = titleY() + 13 + linesHeight(lines) + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            int bodyY = y + titleY() + 13;
            CreateStyle.paper(g, x, y, w, h, paper, seed, BOARD, bodyY + 9, LINE);
            drawTitle(g, paper, title, x + 7, y + titleY(), w - 14);
            drawLines(g, lines, x + 7, bodyY, paper.ink);
        }
    }

    /**
     * The Generator Balance keys: one big key per mode, the live (server's) mode latched down. Clicking sends the choice to
     * the server, which only takes it from an operator (or the host of a single-player world); everyone else sees the keys
     * greyed with a note.
     */
    private class ButtonsBlock extends Block {
        private static final int KEY_H = 22, GAP = 4;
        private final CreateStyle.Paper paper;
        private final Component title;
        private final String body;
        private final List<String> modes;
        private final List<Component> labels;
        private final int seed;
        private List<Line> lines = List.of();
        private boolean stacked;
        private int keysY;

        ButtonsBlock(CreateStyle.Paper paper, Component title, String body, List<String> modes, List<Component> labels, int seed) {
            super(true);
            this.paper = paper;
            this.title = title;
            this.body = body;
            this.modes = modes;
            this.labels = labels;
            this.seed = seed;
        }

        private boolean mayChange() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && (mc.player.hasPermissions(2) || mc.getSingleplayerServer() != null);
        }

        private int keyX(int i) {
            return stacked ? x + 7 : x + 7 + i * ((w - 14 - GAP * (modes.size() - 1)) / modes.size() + GAP);
        }

        private int keyY(int i) {
            return y + (stacked ? keysY + i * (KEY_H + GAP) : keysY);
        }

        private int keyW() {
            return stacked ? w - 14 : (w - 14 - GAP * (modes.size() - 1)) / modes.size();
        }

        private int keyAt(int mx, int my) {
            for (int i = 0; i < modes.size(); i++) {
                if (CreateStyle.in(mx, my, keyX(i), keyY(i), keyW(), KEY_H)) {
                    return i;
                }
            }
            return -1;
        }

        private int titleY() {
            return paper == CreateStyle.Paper.WARN ? 12 : 10;
        }

        @Override
        void measure(int width) {
            w = width;
            stacked = width < 260;
            lines = wrap(body, width - 14, paper.accent);
            keysY = titleY() + 13 + linesHeight(lines) + 6 + LINE + 5;
            h = keysY + (stacked ? modes.size() * (KEY_H + GAP) - GAP : KEY_H) + 8;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            int bodyY = y + titleY() + 13;
            CreateStyle.paper(g, x, y, w, h, paper, seed, BOARD, bodyY + 9, LINE);
            drawTitle(g, paper, title, x + 7, y + titleY(), w - 14);
            drawLines(g, lines, x + 7, bodyY, paper.ink);
            int ny = y + titleY() + 13 + linesHeight(lines) + 6;
            com.cio.createinteroperable.generation.GeneratorBalance.Mode now = com.cio.createinteroperable.generation.GeneratorBalance.synced();
            g.drawString(font, Lang.component("generation.now", Lang.component(now.labelKey())), x + 7, ny, paper.ink, false);
            com.cio.createinteroperable.generation.GeneratorBalance.Mode pending = com.cio.createinteroperable.generation.GeneratorBalance.syncedPending();
            if (pending != now) {
                // Restart-only: show what the next start will use beside what is in force.
                Component after = Lang.component("generation.pending", Lang.component(pending.labelKey()));
                g.drawString(font, after, x + w - 7 - font.width(after), ny, paper.ink, false);
            }
            boolean may = mayChange();
            int over = hover ? keyAt(mx, my) : -1;
            for (int i = 0; i < modes.size(); i++) {
                boolean latched = modes.get(i).equals(now.name());
                CreateStyle.key(g, font, keyX(i), keyY(i), keyW(), KEY_H, labels.get(i).getString(), latched,
                        may && over == i, 0);
                if (!may) {
                    g.fill(keyX(i) + 1, keyY(i) + 1, keyX(i) + keyW() - 1, keyY(i) + KEY_H - 1, 0x66404040);
                }
            }
        }

        @Override
        boolean click(int mx, int my) {
            int i = keyAt(mx, my);
            if (i < 0 || !mayChange()) {
                return false;
            }
            clickSound();
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.cio.createinteroperable.generation.GeneratorBalanceSetPacket(
                    com.cio.createinteroperable.generation.GeneratorBalance.Mode.valueOf(modes.get(i))));
            return true;
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            return keyAt(mx, my) >= 0 && !mayChange() ? List.of(Lang.component("generation.operators_only")) : List.of();
        }
    }

    /**
     * A live read-out of one mod's generator setting (Electro Energetics' {@code rotorStressMultiplier} or Power Grid's
     * {@code torqueForStress}), what it gives per SU, the ratio between the two mods, and, while Auto-Balance overrides it,
     * the value CIO is really using. Read from the mods' own configs each time the page is laid out; yellow paper while the
     * value is not the mod's default.
     */
    private class ValuesBlock extends Block {
        private final Component title;
        private final String body;
        private final boolean cee;
        private final int seed;
        private CreateStyle.Paper paper;
        private List<FormattedCharSequence> rows = List.of();
        private List<Line> lines = List.of();

        ValuesBlock(CreateStyle.Paper paper, Component title, String body, String which, int seed) {
            super(false);
            this.paper = paper;
            this.title = title;
            this.body = body;
            this.cee = which.equals("cee");
            this.seed = seed;
        }

        private String num(double v) {
            return String.format(java.util.Locale.ROOT, v == Math.rint(v) && Math.abs(v) < 1.0E6 ? "%.1f" : "%.2f", v);
        }

        @Override
        void measure(int width) {
            w = width;
            var src = com.cio.createinteroperable.generation.GeneratorBalance.rateSource();
            double ceeM = src == null ? Double.NaN : src.ceeStressMultiplier();
            double pgT = src == null ? Double.NaN : src.pgTorqueForStress();
            double mine = cee ? ceeM : pgT;
            double def = cee ? com.cio.createinteroperable.generation.GeneratorBalance.RateSource.CEE_STRESS_DEFAULT : com.cio.createinteroperable.generation.GeneratorBalance.RateSource.PG_TORQUE_DEFAULT;
            List<Component> out = new ArrayList<>();
            if (!(mine > 0) || !(ceeM > 0) || !(pgT > 0)) {
                out.add(Lang.component("manual.values.unavailable"));
                paper = CreateStyle.Paper.NOTE;
            } else {
                var mode = com.cio.createinteroperable.generation.GeneratorBalance.synced();
                float effCee = com.cio.createinteroperable.generation.GeneratorBalance.ceeStressMultiplier(mode, (float) ceeM, (float) pgT);
                float effPg = com.cio.createinteroperable.generation.GeneratorBalance.pgTorqueForStress(mode, (float) pgT, (float) ceeM);
                out.add(Lang.component("manual.values.now", cee ? "rotorStressMultiplier" : "torqueForStress", num(mine)));
                out.add(Lang.component("manual.values.default", num(def)));
                out.add(Lang.component("manual.values.rate", num(cee ? com.cio.createinteroperable.generation.GeneratorBalance.ceeWattsPerSu(ceeM) : com.cio.createinteroperable.generation.GeneratorBalance.pgWattsPerSu(pgT))));
                float inForce = cee ? effCee : effPg;
                if (Math.abs(inForce - mine) > 1.0E-3 * Math.max(1.0, Math.abs(mine))) {
                    out.add(Lang.component("manual.values.balance", Lang.component(mode.labelKey()), num(inForce)));
                }
                out.add(Lang.component("manual.values.ratio",
                        String.format(java.util.Locale.ROOT, "%.2f", com.cio.createinteroperable.generation.GeneratorBalance.ceeWattsPerSu(effCee) / com.cio.createinteroperable.generation.GeneratorBalance.pgWattsPerSu(effPg))));
                paper = Math.abs(mine - def) > 1.0E-4 * Math.max(1.0, Math.abs(def))
                        ? CreateStyle.Paper.STICKY : CreateStyle.Paper.NOTE;
            }
            List<FormattedCharSequence> seqs = new ArrayList<>();
            for (Component row : out) {
                seqs.addAll(font.split(row, width - 26));
            }
            rows = seqs;
            lines = wrap(body, width - 14, paper.accent);
            h = 10 + 13 + rows.size() * LINE + 5 + linesHeight(lines) + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, paper, seed, BOARD, 0, 0);
            drawTitle(g, paper, title, x + 7, y + 10, w - 14);
            int ly = y + 23;
            CreateStyle.disc(g, x + 11.5, ly + 4, 3, (paper.ink & 0x00FFFFFF) | 0x90000000);
            for (int i = 0; i < rows.size(); i++) {
                g.drawString(font, rows.get(i), x + 20, ly, i == 0 ? paper.ink : (paper.ink & 0x00FFFFFF) | 0xB0000000, false);
                ly += LINE;
            }
            drawLines(g, lines, x + 7, ly + 5, paper.ink);
        }
    }

    private void drawTitle(GuiGraphics g, CreateStyle.Paper paper, Component title, int x, int y, int room) {
        MutableComponent bold = title.copy().withStyle(ChatFormatting.BOLD);
        float scale = font.width(bold) > room ? room / (float) font.width(bold) : 1f;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, bold, 0, 0, paper.ink, false);
        g.pose().popPose();
        g.fill(x, y + 10, x + Math.min(room, Math.round(font.width(bold) * scale)), y + 11, (paper.ink & 0x00FFFFFF) | 0x60000000);
    }

    /** A pin legend: a coloured dot per pin and what it does. */
    private class PinsBlock extends Block {
        private final Component title;
        private final List<ManualPages.PinColor> pins;
        private final List<Component> labels;
        private final int seed;
        private final List<List<FormattedCharSequence>> wrapped = new ArrayList<>();

        PinsBlock(Component title, List<ManualPages.PinColor> pins, List<Component> labels, boolean wide, int seed) {
            super(wide);
            this.title = title;
            this.pins = pins;
            this.labels = labels;
            this.seed = seed;
        }

        @Override
        void measure(int width) {
            w = width;
            wrapped.clear();
            int lines = 0;
            for (Component label : labels) {
                List<FormattedCharSequence> seqs = font.split(marked(label.getString(), CreateStyle.Paper.NOTE.accent), width - 26);
                wrapped.add(seqs);
                lines += seqs.size();
            }
            h = 10 + 13 + lines * LINE + (labels.size() - 1) * 3 + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, CreateStyle.Paper.NOTE, seed, BOARD, 0, 0);
            drawTitle(g, CreateStyle.Paper.NOTE, title, x + 7, y + 10, w - 14);
            int ly = y + 23;
            for (int i = 0; i < wrapped.size(); i++) {
                int colour = pins.get(i).argb();
                CreateStyle.disc(g, x + 11.5, ly + 4, 4, 0xFF1E1E20);
                CreateStyle.disc(g, x + 11.5, ly + 4, 3, colour);
                g.fill(x + 10, ly + 2, x + 11, ly + 3, 0xA0FFFFFF);
                for (FormattedCharSequence seq : wrapped.get(i)) {
                    g.drawString(font, seq, x + 19, ly, CreateStyle.Paper.NOTE.ink, false);
                    ly += LINE;
                }
                ly += 3;
            }
        }
    }

    /**
     * One config option on a settings page: the option's own name and tooltip (its config translation), then what it
     * is now, its default, its range and when a change takes effect, read live from {@link CIOConfig#SPEC}. A changed
     * option sits on yellow paper; a switch shows a lamp.
     */
    private class ConfigBlock extends Block {
        private final Component title;
        private final String body;
        private final List<String> path;
        private final int seed;
        private List<FormattedCharSequence> status = List.of();
        private List<Line> lines = List.of();

        ConfigBlock(Note note, Component title, String body, int seed) {
            super(false);
            this.title = title;
            this.body = body;
            this.path = List.of(note.items().get(0).split("\\."));
            this.seed = seed;
        }

        @Nullable
        private ModConfigSpec.ValueSpec spec() {
            Object spec = CIOConfig.SPEC.getSpec().get(path);
            return spec instanceof ModConfigSpec.ValueSpec v ? v : null;
        }

        @Nullable
        private Object current() {
            ModConfigSpec.ValueSpec spec = spec();
            if (!CIOConfig.SPEC.isLoaded()) {
                return spec == null ? null : spec.getDefault();
            }
            Object value = CIOConfig.SPEC.getValues().get(path);
            return value instanceof ModConfigSpec.ConfigValue<?> v ? v.get() : null;
        }

        private boolean changed() {
            ModConfigSpec.ValueSpec spec = spec();
            Object now = current();
            return spec != null && now != null && !now.equals(spec.getDefault());
        }

        private CreateStyle.Paper paper() {
            return changed() ? CreateStyle.Paper.STICKY : CreateStyle.Paper.NOTE;
        }

        private Component show(Object value) {
            if (value instanceof Boolean b) {
                return b ? Lang.component("manual.settings.on") : Lang.component("manual.settings.off");
            }
            if (value instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1.0E9) {
                return Component.literal(String.valueOf(d.longValue()));
            }
            if (value instanceof com.cio.createinteroperable.generation.GeneratorBalance.Mode mode) {
                return Lang.component(mode.labelKey());
            }
            return Component.literal(String.valueOf(value));
        }

        @Override
        void measure(int width) {
            w = width;
            ModConfigSpec.ValueSpec spec = spec();
            List<Component> rows = new ArrayList<>();
            if (spec != null) {
                rows.add(Lang.component("manual.settings.now", show(current())));
                rows.add(Lang.component("manual.settings.default", show(spec.getDefault())));
                ModConfigSpec.Range<?> range = spec.getRange();
                if (range != null) {
                    rows.add(Lang.component("manual.settings.range", show(range.getMin()), show(range.getMax())));
                }
                rows.add(switch (spec.restartType()) {
                    case WORLD -> Lang.component("manual.settings.restart.world");
                    case GAME -> Lang.component("manual.settings.restart.game");
                    default -> Lang.component("manual.settings.restart.none");
                });
            }
            List<FormattedCharSequence> seqs = new ArrayList<>();
            for (Component row : rows) {
                seqs.addAll(font.split(row, width - 26));
            }
            status = seqs;
            lines = wrap(body, width - 14, paper().accent);
            h = 10 + 13 + status.size() * LINE + 5 + linesHeight(lines) + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.Paper paper = paper();
            CreateStyle.paper(g, x, y, w, h, paper, seed, BOARD, 0, 0);
            drawTitle(g, paper, title, x + 7, y + 10, w - 14);
            int ly = y + 23;
            Object now = current();
            if (now instanceof Boolean on) {
                CreateStyle.lamp(g, x + 8, ly + 1, 7, on ? CreateStyle.LAMP_GREEN : CreateStyle.LAMP_OFF, on);
            } else {
                CreateStyle.disc(g, x + 11.5, ly + 4, 3, (paper.ink & 0x00FFFFFF) | 0x90000000);
            }
            for (int i = 0; i < status.size(); i++) {
                g.drawString(font, status.get(i), x + 20, ly, i == 0 ? paper.ink : (paper.ink & 0x00FFFFFF) | 0xB0000000, false);
                ly += LINE;
            }
            drawLines(g, lines, x + 7, ly + 5, paper.ink);
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            return changed() && my < y + 23 + status.size() * LINE ? List.of(Lang.component("manual.settings.changed")) : List.of();
        }
    }

    /** The key at the top of every settings page: opens NeoForge's settings screen for CIO, back to the manual after. */
    private class SettingsKeyBlock extends Block {
        private List<FormattedCharSequence> hint = List.of();

        SettingsKeyBlock() {
            super(true);
        }

        @Override
        void measure(int width) {
            w = width;
            hint = font.split(Lang.component("manual.settings.edit_hint"), width - 14);
            h = 6 + 18 + 4 + hint.size() * LINE + 6;
        }

        private boolean overKey(int mx, int my) {
            return CreateStyle.in(mx, my, x + 6, y + 6, w - 12, 18);
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.card(g, x, y, w, h);
            CreateStyle.key(g, font, x + 6, y + 6, w - 12, 18, Lang.component("manual.settings.edit").getString(), false,
                    hover && overKey(mx, my), 0);
            int ly = y + 6 + 18 + 4;
            for (FormattedCharSequence seq : hint) {
                g.drawString(font, seq, x + 7, ly, ON_CARD, false);
                ly += LINE;
            }
        }

        @Override
        boolean click(int mx, int my) {
            if (!overKey(mx, my)) {
                return false;
            }
            clickSound();
            net.neoforged.fml.ModList.get().getModContainerById("createinteroperable").ifPresent(container ->
                    Minecraft.getInstance().setScreen(new net.neoforged.neoforge.client.gui.ConfigurationScreen(container,
                            ManualScreen.this)));
            return true;
        }
    }

    /**
     * One supported locale: its flag (40 x 26, drawn 1:1 in a dark frame), the language's own name and
     * its code, and a line written in that language. A green lamp marks the language in use.
     */
    private class FlagBlock extends Block {
        private static final int FLAG_W = 40, FLAG_H = 26;
        private final String locale;
        private final Component title;
        private final String body;
        private final int seed;
        private List<Line> lines = List.of();

        FlagBlock(String locale, Component title, String body, int seed) {
            super(false);
            this.locale = locale;
            this.title = title;
            this.body = body;
            this.seed = seed;
        }

        @Override
        void measure(int width) {
            w = width;
            lines = wrap(body, width - 14, CreateStyle.Paper.NOTE.accent);
            h = 8 + FLAG_H + 2 + 6 + linesHeight(lines) + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, CreateStyle.Paper.NOTE, seed, BOARD, 0, 0);
            int fx = x + 7, fy = y + 8;
            g.fill(fx - 1, fy - 1, fx + FLAG_W + 1, fy + FLAG_H + 1, 0xFF2A2724);
            g.blit(ResourceLocation.fromNamespaceAndPath("createinteroperable", "textures/gui/manual/flags/" + locale + ".png"),
                    fx, fy, 0, 0, FLAG_W, FLAG_H, FLAG_W, FLAG_H);
            int tx = fx + FLAG_W + 6;
            int room = x + w - 7 - tx;
            drawTitle(g, CreateStyle.Paper.NOTE, title, tx, fy + 3, room);
            boolean inUse = locale.equals(Minecraft.getInstance().getLanguageManager().getSelected());
            if (inUse) {
                CreateStyle.lamp(g, tx, fy + 15, 6, CreateStyle.LAMP_GREEN, true);
            }
            g.drawString(font, locale, tx + (inUse ? 9 : 0), fy + 15, 0xFF6E6A62, false);
            drawLines(g, lines, x + 7, fy + FLAG_H + 8, CreateStyle.Paper.NOTE.ink);
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            boolean inUse = locale.equals(Minecraft.getInstance().getLanguageManager().getSelected());
            return inUse && my < y + 8 + FLAG_H + 2 ? List.of(Lang.component("manual.languages.in_use")) : List.of();
        }
    }

    /**
     * A list of mods: a lamp (green installed, red missing), then the row's text. A row whose mod has
     * a page that shows on this install opens it when clicked.
     */
    private class ModsBlock extends Block {
        private final Component title;
        private final List<String> rows;
        private final List<Component> labels;
        private final int seed;
        private final List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
        private final List<int[]> spans = new ArrayList<>();

        ModsBlock(Component title, List<String> rows, List<Component> labels, int seed) {
            super(true);
            this.title = title;
            this.rows = rows;
            this.labels = labels;
            this.seed = seed;
        }

        private boolean installed(int i) {
            return net.neoforged.fml.ModList.get().isLoaded(ManualPages.rowMod(rows.get(i)));
        }

        @Nullable
        private Page target(int i) {
            String id = ManualPages.rowPage(rows.get(i));
            Page page = id == null ? null : ManualPages.page(id);
            return page != null && visible(page) && !page.id().equals(pageId) ? page : null;
        }

        @Override
        void measure(int width) {
            w = width;
            wrapped.clear();
            int lines = 0;
            for (Component label : labels) {
                List<FormattedCharSequence> seqs = font.split(marked(label.getString(), CreateStyle.Paper.NOTE.accent), width - 28);
                wrapped.add(seqs);
                lines += seqs.size();
            }
            h = 10 + 13 + lines * LINE + (labels.size() - 1) * 4 + 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, CreateStyle.Paper.NOTE, seed, BOARD, 0, 0);
            drawTitle(g, CreateStyle.Paper.NOTE, title, x + 7, y + 10, w - 14);
            spans.clear();
            int ly = y + 23;
            for (int i = 0; i < wrapped.size(); i++) {
                int top = ly;
                boolean on = installed(i);
                CreateStyle.lamp(g, x + 8, ly + 1, 7, on ? CreateStyle.LAMP_GREEN : CreateStyle.LAMP_RED, true);
                for (FormattedCharSequence seq : wrapped.get(i)) {
                    g.drawString(font, seq, x + 20, ly, on ? CreateStyle.Paper.NOTE.ink : 0xFF6E6A62, false);
                    ly += LINE;
                }
                spans.add(new int[]{top, ly});
                if (hover && target(i) != null && my >= top && my < ly && mx >= x + 4 && mx < x + w - 4) {
                    g.fill(x + 19, ly - 1, x + w - 8, ly, 0x60000000);
                }
                ly += 4;
            }
        }

        private int rowAt(int mx, int my) {
            if (mx < x + 4 || mx >= x + w - 4) {
                return -1;
            }
            for (int i = 0; i < spans.size(); i++) {
                if (my >= spans.get(i)[0] && my < spans.get(i)[1]) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        boolean click(int mx, int my) {
            int i = rowAt(mx, my);
            Page page = i < 0 ? null : target(i);
            if (page != null) {
                openItemPage(page);
                return true;
            }
            return false;
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            int i = rowAt(mx, my);
            if (i < 0) {
                return List.of();
            }
            List<Component> tip = new ArrayList<>();
            tip.add(installed(i) ? Lang.component("manual.mods.installed") : Lang.component("manual.mods.missing"));
            if (target(i) != null) {
                tip.add(Lang.component("manual.mods.open"));
            }
            return tip;
        }
    }

    /** A row of items (each opens its own page when clicked), then body text. */
    private class ItemsBlock extends Block {
        private final Component title;
        private final List<ItemStack> stacks = new ArrayList<>();
        private final String body;
        private final Page page;
        private final int seed;
        private List<Line> lines = List.of();
        private int perRow = 1;

        private final CreateStyle.Paper paper;

        ItemsBlock(CreateStyle.Paper paper, Component title, List<String> items, String body, Page page, int seed) {
            super(true);
            this.paper = paper;
            this.title = title;
            this.body = body;
            this.page = page;
            this.seed = seed;
            for (String id : items) {
                Item item = item(id);
                if (item != null) {
                    stacks.add(new ItemStack(item));
                }
            }
        }

        @Override
        void measure(int width) {
            w = width;
            perRow = Math.max(1, (width - 14) / 24);
            lines = wrap(body, width - 14, paper.accent);
            int iconRows = (stacks.size() + perRow - 1) / perRow;
            h = 23 + iconRows * 24 + 4 + linesHeight(lines) + 6;
        }

        private int slotX(int i) {
            return x + 7 + (i % perRow) * 24;
        }

        private int slotY(int i) {
            return y + 23 + (i / perRow) * 24;
        }

        private int slotAt(int mx, int my) {
            for (int i = 0; i < stacks.size(); i++) {
                if (CreateStyle.in(mx, my, slotX(i), slotY(i), 22, 22)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, paper, seed, BOARD, 0, 0);
            drawTitle(g, paper, title, x + 7, y + 10, w - 14);
            int over = hover ? slotAt(mx, my) : -1;
            for (int i = 0; i < stacks.size(); i++) {
                drawSlot(g, slotX(i), slotY(i), 22, stacks.get(i), i == over, linkedPage(stacks.get(i), page) != null);
            }
            int iconRows = (stacks.size() + perRow - 1) / perRow;
            drawLines(g, lines, x + 7, y + 23 + iconRows * 24 + 4, paper.ink);
        }

        @Override
        boolean click(int mx, int my) {
            int i = slotAt(mx, my);
            Page target = i < 0 ? null : linkedPage(stacks.get(i), page);
            if (target != null) {
                openItemPage(target);
                return true;
            }
            return false;
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            int i = slotAt(mx, my);
            return i < 0 ? List.of() : itemTooltip(stacks.get(i), linkedPage(stacks.get(i), page));
        }
    }

    /** The page covering {@code stack}, unless that is {@code current} (or there is none). */
    @Nullable
    private static Page linkedPage(ItemStack stack, @Nullable Page current) {
        Page page = ManualPages.pageForItem(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        return page == null || page == current || !visible(page) ? null : page;
    }

    private static List<Component> itemTooltip(ItemStack stack, @Nullable Page page) {
        List<Component> tip = new ArrayList<>();
        tip.add(stack.getHoverName());
        if (page != null) {
            tip.add(Lang.component("manual.open_page", Lang.component(page.titleKey()).getString()).withStyle(ChatFormatting.GRAY));
        }
        return tip;
    }

    private void drawSlot(GuiGraphics g, int sx, int sy, int size, ItemStack stack, boolean hover, boolean linked) {
        CreateStyle.Paper p = CreateStyle.Paper.NOTE;
        g.fill(sx, sy, sx + size, sy + size, CreateStyle.mix(p.body, p.edge, 0.9f));
        g.fill(sx + 1, sy + 1, sx + size, sy + size, CreateStyle.mix(p.body, p.edge, 0.35f));
        if (hover) {
            g.fill(sx + 1, sy + 1, sx + size, sy + size, linked ? 0x3348A860 : 0x22000000);
        }
        int off = (size - 16) / 2;
        g.renderItem(stack, sx + off, sy + off);
        if (linked) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.fill(sx + size - 5, sy + 1, sx + size - 1, sy + 5, 0xFF1E1E20);
            g.fill(sx + size - 4, sy + 2, sx + size - 2, sy + 4, CreateStyle.LAMP_GREEN);
            g.pose().popPose();
        }
    }

    /** Every item a section lists, on one note; the ones with a page are marked and open it. */
    private class GridBlock extends Block {
        private final List<ItemStack> stacks;
        private int perRow = 1;

        GridBlock(List<ItemStack> stacks) {
            super(true);
            this.stacks = stacks;
        }

        @Override
        void measure(int width) {
            w = width;
            perRow = Math.max(1, (width - 14) / 20);
            int rowsN = Math.max(1, (stacks.size() + perRow - 1) / perRow);
            h = 23 + rowsN * 20 + 6;
        }

        private int slotAt(int mx, int my) {
            if (mx < x + 7 || my < y + 23) {
                return -1;
            }
            int col = (mx - x - 7) / 20, row = (my - y - 23) / 20;
            int i = row * perRow + col;
            return col < perRow && i < stacks.size() && (mx - x - 7) % 20 < 19 && (my - y - 23) % 20 < 19 ? i : -1;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            CreateStyle.paper(g, x, y, w, h, CreateStyle.Paper.NOTE, 3, BOARD, 0, 0);
            drawTitle(g, CreateStyle.Paper.NOTE, Lang.component("manual.items_title", stacks.size()), x + 7, y + 10, w - 14);
            int over = hover ? slotAt(mx, my) : -1;
            for (int i = 0; i < stacks.size(); i++) {
                drawSlot(g, x + 7 + (i % perRow) * 20, y + 23 + (i / perRow) * 20, 19, stacks.get(i), i == over,
                        linkedPage(stacks.get(i), null) != null);
            }
        }

        @Override
        boolean click(int mx, int my) {
            int i = slotAt(mx, my);
            Page target = i < 0 ? null : linkedPage(stacks.get(i), null);
            if (target != null) {
                openItemPage(target);
                return true;
            }
            return false;
        }

        @Override
        List<Component> tooltip(int mx, int my) {
            int i = slotAt(mx, my);
            return i < 0 ? List.of() : itemTooltip(stacks.get(i), linkedPage(stacks.get(i), null));
        }
    }

    /** The section's creative-tab banner, centred; it plays while the mouse is over it. */
    private class BannerBlock extends Block {
        private final CIOCreativeTab.Section section;

        BannerBlock(CIOCreativeTab.Section section) {
            super(true);
            this.section = section;
        }

        @Override
        void measure(int width) {
            w = width;
            h = 22;
        }

        @Override
        int spacing() {
            return 6;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            if (hover) {
                bannerMs += elapsed;
            }
            int bx = x + (w - 162) / 2;
            g.fill(bx - 2, y, bx + 164, y + 22, 0xFF19181A);
            CreativeTabBanners.drawBanner(g, font, section, bx, y + 2, (int) (bannerMs / CreativeTabBanners.FRAME_MS));
        }
    }

    /** See also: a key per related page, on the board itself. */
    private class LinksBlock extends Block {
        private final List<Page> pages;
        private final List<int[]> keys = new ArrayList<>();

        LinksBlock(List<Page> pages) {
            super(true);
            this.pages = pages;
        }

        @Override
        void measure(int width) {
            w = width;
            keys.clear();
            int kx = 0, ky = 12;
            for (Page page : pages) {
                int kw = Math.min(width, font.width(Lang.component(page.titleKey())) + 28);
                if (kx > 0 && kx + kw > width) {
                    kx = 0;
                    ky += 22;
                }
                keys.add(new int[]{kx, ky, kw});
                kx += kw + 4;
            }
            h = ky + 20;
        }

        private int keyAt(int mx, int my) {
            for (int i = 0; i < keys.size(); i++) {
                int[] k = keys.get(i);
                if (CreateStyle.in(mx, my, x + k[0], y + k[1], k[2], 18)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        void draw(GuiGraphics g, int mx, int my, boolean hover, long elapsed) {
            g.drawString(font, Lang.component("manual.see_also"), x, y, CreateStyle.CAPTION, false);
            int over = hover ? keyAt(mx, my) : -1;
            for (int i = 0; i < keys.size(); i++) {
                int[] k = keys.get(i);
                Page page = pages.get(i);
                CreateStyle.key(g, font, x + k[0], y + k[1], k[2], 18, Lang.component(page.titleKey()).getString(), false, i == over, 20);
                g.renderItem(icon(page), x + k[0] + 3, y + k[1] + 1);
            }
        }

        @Override
        boolean click(int mx, int my) {
            int i = keyAt(mx, my);
            if (i < 0) {
                return false;
            }
            clickSound();
            openItemPage(pages.get(i));
            return true;
        }
    }
}
