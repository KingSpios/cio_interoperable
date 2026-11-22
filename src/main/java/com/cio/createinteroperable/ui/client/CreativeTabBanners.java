package com.cio.createinteroperable.ui.client;

import com.cio.createinteroperable.CIOCreativeTab;
import com.cio.createinteroperable.CIOCreativeTab.Section;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.thermal.TemperatureMods;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Section banners in CIO's creative tab, after Create: Aeronautics / Simulated's
 * creative tab sections (their code is MIT; the banner art here is CIO's own).
 *
 * <p>How it works: when the creative item grid scrolls (vanilla calls
 * {@code ItemPickerMenu.scrollTo} right after filling it for a tab, and on every
 * scroll), {@link #beforeScroll} re-lays CIO's items so each non-empty
 * {@link Section} starts on a fresh row with one row of empty slots in front of
 * it; after the creative screen renders, {@link #render} draws a 162x18 banner
 * and the section title over every empty banner row that is in view. The
 * banners animate while the mouse is over them and pause where they were when it
 * leaves.</p>
 *
 * <p>Banner art: {@code textures/gui/creative_banner/<section id>.png}, a strip
 * of {@link #FRAMES} frames of 162x18 stacked vertically, {@link #FRAME_MS} ms each.</p>
 */
public final class CreativeTabBanners {
    public static final int FRAMES = 16;
    public static final int FRAME_MS = 150;

    private static final int COLUMNS = 9;
    private static final int WIDTH = 162;
    private static final int ROW = 18;
    /** Rows the creative grid shows at once. */
    private static final int VISIBLE_ROWS = 5;

    private static final Section[] SECTIONS = Section.values();
    private static final ResourceLocation[] TEXTURES = new ResourceLocation[SECTIONS.length];
    static {
        for (Section section : SECTIONS) {
            TEXTURES[section.ordinal()] = ResourceLocation.fromNamespaceAndPath(
                    CreateInteroperable.ID, "textures/gui/creative_banner/" + section.id() + ".png");
        }
    }

    /** Banner row (grid row index) per section, -1 for a section with no items. */
    private static final int[] bannerRows = new int[SECTIONS.length];
    private static boolean active;
    private static int currentRow;
    /** Animation time per section, advanced only while hovered. */
    private static final double[] playedMs = new double[SECTIONS.length];
    private static long lastFrameMillis = Util.getMillis();

    private CreativeTabBanners() {
    }

    /**
     * Called at the head of {@code ItemPickerMenu.scrollTo}. Pads a freshly
     * filled CIO grid into the sectioned layout (an already padded one is left
     * alone) and decides whether banners can be drawn.
     */
    public static void beforeScroll(boolean cioTab, List<ItemStack> items) {
        if (!cioTab) {
            active = false;
            return;
        }
        int[] counts = CIOCreativeTab.sectionCounts();
        int total = 0;
        int padded = 0;
        int row = 0;
        Arrays.fill(bannerRows, -1);
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] <= 0) {
                continue;
            }
            total += counts[i];
            bannerRows[i] = row;
            int itemRows = Math.ceilDiv(counts[i], COLUMNS);
            row += 1 + itemRows;
            padded += COLUMNS * (1 + itemRows);
        }
        if (total == 0) {
            active = false;
            return;
        }
        if (items.size() == total) {
            List<ItemStack> laidOut = new ArrayList<>(padded);
            int from = 0;
            for (int count : counts) {
                if (count <= 0) {
                    continue;
                }
                addEmpty(laidOut, COLUMNS);
                laidOut.addAll(items.subList(from, from + count));
                from += count;
                addEmpty(laidOut, (COLUMNS - count % COLUMNS) % COLUMNS);
            }
            items.clear();
            items.addAll(laidOut);
        }
        active = items.size() == padded;
    }

    /** The grid's top row after the scroll, from {@code getRowIndexForScroll}. */
    public static void scrolledTo(int row) {
        currentRow = row;
    }

    public static boolean active() {
        return active;
    }

    private static void addEmpty(List<ItemStack> list, int n) {
        for (int i = 0; i < n; i++) {
            list.add(ItemStack.EMPTY);
        }
    }

    /** Called at the tail of the creative screen's render while CIO's tab is selected. */
    public static void render(AbstractContainerScreen<?> screen, GuiGraphics graphics, int mouseX, int mouseY) {
        long now = Util.getMillis();
        long elapsed = Math.min(now - lastFrameMillis, 1000L);
        lastFrameMillis = now;
        if (!active) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int left = screen.getGuiLeft() + 8;
        int top = screen.getGuiTop() + 17;

        graphics.pose().pushPose();
        // Above the slot highlight, below the carried item (z 232) and tooltips (z 400).
        graphics.pose().translate(0, 0, 200);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        for (Section section : SECTIONS) {
            int i = section.ordinal();
            int rel = bannerRows[i] - currentRow;
            if (bannerRows[i] < 0 || rel < 0 || rel >= VISIBLE_ROWS) {
                continue;
            }
            int y = top + rel * ROW;
            boolean hovered = mouseX >= left && mouseX < left + WIDTH && mouseY >= y && mouseY < y + ROW;
            if (hovered) {
                playedMs[i] += elapsed;
            }
            int frame = (int) (playedMs[i] / FRAME_MS) % FRAMES;
            graphics.blit(TEXTURES[i], left, y, 0, frame * ROW, WIDTH, ROW, WIDTH, ROW * FRAMES);

            Component title = title(section);
            int textWidth = font.width(title);
            float scale = textWidth > WIDTH - 12 ? (WIDTH - 12) / (float) textWidth : 1f;
            int boxWidth = Math.round(textWidth * scale) + 6;
            graphics.fill(left + 3, y + 3, left + 3 + boxWidth, y + ROW - 3, background(section));
            graphics.pose().pushPose();
            graphics.pose().translate(left + 6, y + 5 + (1 - scale) * 4f, 0);
            graphics.pose().scale(scale, scale, 1f);
            graphics.drawString(font, title, 0, 0, textColour(section), true);
            graphics.pose().popPose();
        }
        RenderSystem.disableBlend();
        graphics.pose().popPose();
    }

    /**
     * One section banner at (x, y), 162 x 18, frame {@code frame} of {@link #FRAMES}, with its title box
     * (the Interoperable Manual's overview pages draw these too).
     */
    public static void drawBanner(GuiGraphics graphics, Font font, Section section, int x, int y, int frame) {
        RenderSystem.enableBlend();
        graphics.blit(TEXTURES[section.ordinal()], x, y, 0, Math.floorMod(frame, FRAMES) * ROW, WIDTH, ROW, WIDTH, ROW * FRAMES);
        Component title = title(section);
        int textWidth = font.width(title);
        float scale = textWidth > WIDTH - 12 ? (WIDTH - 12) / (float) textWidth : 1f;
        int boxWidth = Math.round(textWidth * scale) + 6;
        graphics.fill(x + 3, y + 3, x + 3 + boxWidth, y + ROW - 3, background(section));
        graphics.pose().pushPose();
        graphics.pose().translate(x + 6, y + 5 + (1 - scale) * 4f, 0);
        graphics.pose().scale(scale, scale, 1f);
        graphics.drawString(font, title, 0, 0, textColour(section), true);
        graphics.pose().popPose();
        RenderSystem.disableBlend();
    }

    /** Title box colour (ARGB). */
    public static int background(Section section) {
        return switch (section) {
            case ELECTRO_ENERGETICS -> 0xC0102A4A; // deep blue
            case COMPUTER_ENERGETICS -> 0xC0142A1C; // terminal green-black
            case POWER_GRID -> 0xC04A1E10; // dark copper
            case INTEROPERABLE -> 0xC0262E36; // slate
            case CLIMATE -> 0xC03A2A1A; // brown
            case FURNITURE -> 0xC0352418; // walnut
            case TEXEL_UTOPIA -> 0xC0203A2C; // signal green-grey
            case EXPERIMENTAL -> 0xC0302040; // lab purple
        };
    }

    public static int textColour(Section section) {
        return switch (section) {
            case ELECTRO_ENERGETICS -> 0xFFBFE6FF;
            case COMPUTER_ENERGETICS -> 0xFFB8F5C4;
            case POWER_GRID -> 0xFFFFD2A8;
            case INTEROPERABLE -> 0xFFF0F0E6;
            case CLIMATE -> 0xFFFFE0B0;
            case FURNITURE -> 0xFFF2DEC0;
            case TEXEL_UTOPIA -> 0xFFD8F0C8;
            case EXPERIMENTAL -> 0xFFE6D2FF;
        };
    }

    public static Component title(Section section) {
        if (section == Section.CLIMATE) {
            if (TemperatureMods.usingColdSweat()) {
                return Lang.component("creative_section.cold_sweat");
            }
            if (TemperatureMods.usingLegendarySurvival()) {
                return Lang.component("creative_section.legendary_survival");
            }
        }
        return Lang.component("creative_section." + section.id());
    }
}
