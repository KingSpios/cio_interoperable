package com.cio.createinteroperable.trafficsignal.client;

import com.cio.createinteroperable.trafficsignal.*;

import com.cio.createinteroperable.trafficsignal.SignalLang;
import com.cio.createinteroperable.trafficsignal.TrafficSignalBlockEntity.Mode;
import com.simibubi.create.foundation.gui.AllIcons;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import com.cio.createinteroperable.api.client.ScreenStyleApi;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A train signal's screen (any {@link TrainSignalHead}), in Create's train-schedule art like the Traffic Light's.
 *
 * <ul>
 *   <li><b>Aspects</b>: one schedule card per aspect, checked top to bottom. Header: its name
 *   (click to rename; computers use it), the four lenses (click cycles off / on / blinking,
 *   right-click back) and the top lens's colour chip. Second row: the redstone range it answers to
 *   (arrows or scroll) and a button that shows it now in manual mode. Remove / duplicate / move as in
 *   Create; "+" adds one (up to 16). The arrow marks the aspect shown.</li>
 *   <li><b>Mode</b>: Redstone (dust below), Create signal (below), Manual, Computer, each with what it
 *   reads now; the scan depth (1-15 blocks); how Create's signal states count as strengths. A Searchsley or Topsley
 *   paired with a TPS Signal monitor offers TPS, Manual and Computer instead (its TPS aspect set), with no scan
 *   depth but an averaging window (1-60 s of real time, like Spark's 5 s / 10 s / 1 min); its ranges are whole TPS
 *   (0-20).</li>
 * </ul>
 */
public class TrainSignalScreen extends Screen {
    private static final ResourceLocation SCHEDULE = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/schedule.png");
    private static final ResourceLocation WIDGETS = ResourceLocation.fromNamespaceAndPath("create", "textures/gui/widgets.png");
    private static final int BG_W = 256, BG_H = 226;
    private static final int LIST_X0 = 16, LIST_Y0 = 16, LIST_X1 = 236, LIST_Y1 = 189;
    private static final int CARD_X = 25, CARD_W = 195, CARD_H_BASE = 44, FIRST_Y = 25, GAP = 10;
    /** The display row (pill + slider) of a lens with many displays, below the range row. */
    private static final int DISP_Y = 44, SLIDER_Y = 64, CARD_H_SLIDER = 78;
    /** Slider notches: first notch x and spacing (card-relative). */
    private static final int NOTCH_X0 = 30, NOTCH_STEP = 10;
    private static final int PILL_X0 = 28, PILL_X1 = 168;
    private static final int MODE_H = 32;
    private static final int BAR_Y = 196, TAB_ASPECTS_X = 21, TAB_MODE_X = 41, DONE_X = BG_W - 42;
    /** Header: name, lenses, colour chip. */
    private static final int NAME_X = 22, NAME_W = 62;
    /** Lenses start here, 16 px each; a lens with several colours has its 5 px colour chip right after it. */
    private static final int LENS_X0 = 88, LAMP_Y = 4;
    /** Second row: range arrows and the show button. */
    private static final int ROW2_Y = 26, MIN_L = 24, MIN_R = 42, MAX_L = 58, MAX_R = 76, SHOW_X = 92;

    private static final int TEXT_DARK = 0xFF505050;
    private static final int LENS_OFF = 0xFF2E3032;

    private final BlockPos pos;
    private int tab;
    private double scroll;
    private final List<Component> tooltip = new ArrayList<>();
    @Nullable
    private EditBox nameBox;
    private int editing = -1;

    TrainSignalScreen(BlockPos pos) {
        super(titleFor(pos));
        this.pos = pos;
    }

    /** The screen's title: the signal's own block name, or "CEE-wired TPS Monitor Signal / Indicator" while paired with a TPS monitor. */
    private static Component titleFor(BlockPos pos) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof TrainSignalBlockEntity be && be.isTpsPaired()) {
            return SignalLang.component(be.head() == TrainSignalHead.TOPSLEY
                    ? "train_signal.screen.title_tps_topsley" : "train_signal.screen.title_tps_searchsley");
        }
        return mc.level != null ? mc.level.getBlockState(pos).getBlock().getName() : SignalLang.component("train_signal.screen.title");
    }

    /** Aspect card height: taller for a head whose lens uses the display slider. */
    private int cardH() {
        TrainSignalBlockEntity be = signal();
        return be != null && be.head().usesSlider() ? CARD_H_SLIDER : CARD_H_BASE;
    }

    /** The first lens of {@code head} using the display slider, or -1. */
    private static int sliderLens(TrainSignalHead head) {
        for (int i = 0; i < head.lensCount(); i++) {
            if (head.usesSlider(i)) {
                return i;
            }
        }
        return -1;
    }

    private int left() {
        return (width - BG_W) / 2;
    }

    private int top() {
        return (height - BG_H) / 2;
    }

    @Nullable
    private TrainSignalBlockEntity signal() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(pos) instanceof TrainSignalBlockEntity be ? be : null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (signal() == null) {
            onClose();
        }
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    // --- drawing helpers (Create's schedule sheet) --------------------------------------

    private static void sheet(GuiGraphics g, int x, int y, int u, int v, int w, int h) {
        g.blit(SCHEDULE, x, y, u, v, w, h, 256, 256);
    }

    private static void stretch(GuiGraphics g, int x, int y, int w, int h, int u, int v, int uw, int vh) {
        if (w > 0 && h > 0) {
            g.blit(SCHEDULE, x, y, w, h, u, v, uw, vh, 256, 256);
        }
    }

    private static void card(GuiGraphics g, int x, int y, int w, int h, boolean lightHeader) {
        stretch(g, x, y + 1, w, h - 2, 7, 233, 1, 1);
        stretch(g, x + 1, y, w - 2, h, 7, 233, 1, 1);
        stretch(g, x + 1, y + 1, w - 2, h - 2, 5, 233, 1, 1);
        stretch(g, x + 2, y + 2, w - 4, h - 4, 6, 233, 1, 1);
        if (lightHeader) {
            stretch(g, x + 2, y + 2, w - 4, Math.min(22, h - 4), 7, 233, 1, 1);
        }
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean inList(double mx, double my) {
        return in(mx, my, left() + LIST_X0, top() + LIST_Y0, LIST_X1 - LIST_X0, LIST_Y1 - LIST_Y0);
    }

    private void button(GuiGraphics g, int x, int y, AllIcons icon, boolean active, boolean green, int mx, int my) {
        int u = active ? 36 : green ? 72 : in(mx, my, x, y, 18, 18) ? 18 : 0;
        g.blit(WIDGETS, x, y, u, 0, 18, 18, 256, 256);
        icon.render(g, x + 1, y + 1);
    }

    private void lens(GuiGraphics g, int x, int y, LensColour colour, Mode mode, boolean hover) {
        boolean blinkLit = (System.currentTimeMillis() / 500) % 2 == 0;
        boolean lit = mode == Mode.ON || (mode == Mode.BLINK && blinkLit);
        int frame = hover ? 0xFFDDDDDD : 0xFF1C1C1C;
        g.fill(x + 1, y, x + 15, y + 16, frame);
        g.fill(x, y + 1, x + 16, y + 15, frame);
        g.fill(x + 2, y + 2, x + 14, y + 14, 0xFF101010);
        face(g, x + 2, y + 2, 12, colour, lit);
        if (mode == Mode.BLINK) {
            g.fill(x + 6, y + 15, x + 10, y + 16, 0xFFFFD040);
        }
    }

    /**
     * A lens face {@code size} px square: lit in its colour, or for a symbol display the dark lens with
     * the lit symbol on it (the generated, already coloured {@code glyph_<name>.png}); dark when not lit.
     */
    private static void face(GuiGraphics g, int x, int y, int size, LensColour colour, boolean lit) {
        int fill = lit && colour.glyph == null ? colour.argb : LENS_OFF;
        g.fill(x + 1, y, x + size - 1, y + size, fill);
        g.fill(x, y + 1, x + size, y + size - 1, fill);
        if (lit && colour.glyph != null) {
            ResourceLocation glyph = com.cio.createinteroperable.CreateInteroperable.rl("textures/block/topsley/glyph_" + colour.glyph + ".png");
            g.blit(glyph, x, y, size, size, 0, 0, 32, 32, 32, 32);
        } else if (lit) {
            g.fill(x + 2, y + 2, x + 5, y + 4, 0x90FFFFFF);
        }
    }

    /** Where each lens of {@code head} sits on a card (relative x). */
    private static int[] lensX(TrainSignalHead head) {
        int[] xs = new int[head.lensCount()];
        int x = LENS_X0;
        for (int i = 0; i < xs.length; i++) {
            xs[i] = x;
            x += head.colours(i).length > 1 ? 23 : 18;
        }
        return xs;
    }

    private static LensColour colourOf(TrainSignalHead head, TrainSignalAspect aspect, int lens) {
        return head.colours(lens)[Math.min(aspect.colour(lens), head.colours(lens).length - 1)];
    }

    private static MutableComponent lampName(TrainSignalHead head, int lens) {
        return SignalLang.component("train_signal.lamp." + head.lensName(lens));
    }

    // --- render ----------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        tooltip.clear();
        int l = left(), t = top();
        TrainSignalBlockEntity be = signal();
        sheet(g, l, t, 0, 0, BG_W, BG_H);
        FormattedCharSequence titleText = title.getVisualOrderText();
        // The shared Create-style header: slate bar, near-white shadowed title on the left, as every CIO Create-style screen.
        ScreenStyleApi.header(g, font, l, t, ScreenStyleApi.HeaderColour.SLATE, this.title, null);
        if (be == null) {
            return;
        }
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight(be) - LIST_Y1));
        g.enableScissor(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y1);
        if (tab == 0) {
            renderAspects(g, be, mx, my);
        } else {
            renderMode(g, be, mx, my);
        }
        g.disableScissor();
        g.fillGradient(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y0 + 10, 0x77000000, 0x00000000);
        g.fillGradient(l + LIST_X0, t + LIST_Y1 - 10, l + LIST_X1, t + LIST_Y1, 0x00000000, 0x77000000);
        renderBar(g, be, mx, my);
        if (nameBox != null) {
            nameBox.render(g, mx, my, partialTick);
        }
        if (!tooltip.isEmpty()) {
            g.renderComponentTooltip(font, tooltip, mx, my);
        }
    }

    private int contentHeight(TrainSignalBlockEntity be) {
        if (tab == 0) {
            int n = be.aspects().size();
            int end = FIRST_Y + n * (cardH() + GAP);
            return (n < TrainSignalBlockEntity.MAX_ASPECTS ? end + 16 : end - GAP) + 8;
        }
        return FIRST_Y + 6 * (MODE_H + 6) + 8;
    }

    private void renderAspects(GuiGraphics g, TrainSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        stretch(g, l + 33, t + LIST_Y0, 3, LIST_Y1 - LIST_Y0, 5, 235, 3, 1);
        List<TrainSignalAspect> aspects = be.aspects();
        boolean hoverList = inList(mx, my);
        int y = FIRST_Y;
        for (int i = 0; i < aspects.size(); i++) {
            TrainSignalAspect aspect = aspects.get(i);
            int cx = l + CARD_X, cy = t + y - off;
            boolean current = i == be.current();
            card(g, cx, cy, CARD_W, cardH(), current);
            stretch(g, cx + 8, cy, 3, cardH() + (i + 1 < aspects.size() ? GAP : 0), 5, 237, 3, 1);
            sheet(g, cx + 4, cy + 5, 209, 239, 11, 16);
            sheet(g, cx + 4, cy + ROW2_Y + 1, 1, 239, 11, 16);

            // Name.
            if (editing != i) {
                Component name = be.aspectLabel(i);
                String clipped = font.plainSubstrByWidth(name.getString(), NAME_W);
                g.drawString(font, clipped, cx + NAME_X, cy + 8, aspect.name().isEmpty() ? 0xFFB0B0B0 : 0xFFFFFFFF, true);
            }
            if (hoverList && in(mx, my, cx + NAME_X - 2, cy + 3, NAME_W + 4, 18) && editing != i) {
                tooltip.add(be.aspectLabel(i).copy().withStyle(ChatFormatting.WHITE));
                tooltip.add(SignalLang.component("train_signal.screen.name_hint").withStyle(ChatFormatting.GRAY));
            }

            // Lenses, and a colour chip after each lens that has more than one colour.
            TrainSignalHead head = be.head();
            int[] lensX = lensX(head);
            for (int lamp = 0; lamp < head.lensCount(); lamp++) {
                int lx = cx + lensX[lamp], ly = cy + LAMP_Y;
                LensColour colour = colourOf(head, aspect, lamp);
                boolean hover = hoverList && in(mx, my, lx, ly, 16, 16);
                lens(g, lx, ly, colour, aspect.lamp(lamp), hover);
                if (hover) {
                    tooltip.add(SignalLang.component("traffic_signal.goggles.lamp", lampName(head, lamp),
                            SignalLang.component("traffic_signal.mode." + aspect.lamp(lamp).key())));
                    tooltip.add(SignalLang.component("traffic_signal.screen.lamp_hint").withStyle(ChatFormatting.GRAY));
                }
                if (head.colours(lamp).length > 1 && !head.usesSlider(lamp)) {
                    int chipX = lx + 17;
                    boolean chipHover = hoverList && in(mx, my, chipX, ly, 5, 16);
                    g.fill(chipX, ly, chipX + 5, ly + 16, chipHover ? 0xFFDDDDDD : 0xFF1C1C1C);
                    g.fill(chipX + 1, ly + 1, chipX + 4, ly + 15, colour.argb);
                    if (chipHover) {
                        tooltip.add(SignalLang.component("train_signal.screen.colour", lampName(head, lamp),
                                SignalLang.component("train_signal.colour." + colour.key())));
                        tooltip.add(SignalLang.component("train_signal.screen.colour_hint").withStyle(ChatFormatting.GRAY));
                    }
                }
            }

            // Range.
            int ry = cy + ROW2_Y;
            sheet(g, cx + MIN_L, ry + 6, 161, 247, 4, 8);
            sheet(g, cx + MIN_R, ry + 6, 166, 247, 4, 8);
            sheet(g, cx + MAX_L, ry + 6, 161, 247, 4, 8);
            sheet(g, cx + MAX_R, ry + 6, 166, 247, 4, 8);
            centred(g, String.valueOf(aspect.min()), cx + (MIN_L + MIN_R + 4) / 2, ry + 6);
            g.drawString(font, "-", cx + (MIN_R + MAX_L + 4) / 2 - font.width("-") / 2, ry + 6, 0xFFA0A0A0, true);
            centred(g, String.valueOf(aspect.max()), cx + (MAX_L + MAX_R + 4) / 2, ry + 6);
            if (hoverList && in(mx, my, cx + MIN_L - 4, ry + 2, MIN_R - MIN_L + 12, 16)) {
                tooltip.add(SignalLang.component(tpsPaired() ? "train_signal.screen.range_min_tps" : "train_signal.screen.range_min", aspect.min()));
                tooltip.add(SignalLang.component("train_signal.screen.range_hint").withStyle(ChatFormatting.GRAY));
            }
            if (hoverList && in(mx, my, cx + MAX_L - 4, ry + 2, MAX_R - MAX_L + 12, 16)) {
                tooltip.add(SignalLang.component(tpsPaired() ? "train_signal.screen.range_max_tps" : "train_signal.screen.range_max", aspect.max()));
                tooltip.add(SignalLang.component("train_signal.screen.range_hint").withStyle(ChatFormatting.GRAY));
            }
            boolean showing = be.source() == TrainSignalBlockEntity.Source.MANUAL && be.manualIndex() == i;
            button(g, cx + SHOW_X, ry - 1, AllIcons.I_PLAY, false, showing, mx, my);
            if (hoverList && in(mx, my, cx + SHOW_X, ry - 1, 18, 18)) {
                tooltip.add(SignalLang.component("train_signal.screen.show"));
            }

            // Display row: the selected display in a schedule pill, arrows either side, and the slider.
            int sliderLens = sliderLens(head);
            if (sliderLens >= 0) {
                drawDisplayRow(g, head, aspect, sliderLens, cx, cy, mx, my, hoverList);
            }

            // Card buttons.
            sheet(g, cx + CARD_W - 14, cy + 2, 51, 243, 12, 12);
            if (aspects.size() < TrainSignalBlockEntity.MAX_ASPECTS) {
                sheet(g, cx + CARD_W - 14, cy + cardH() - 14, 65, 243, 12, 12);
            }
            if (i > 0) {
                sheet(g, cx + CARD_W, cy + 8, 51, 230, 12, 12);
            }
            if (i < aspects.size() - 1) {
                sheet(g, cx + CARD_W, cy + 22, 65, 230, 12, 12);
            }
            hint(mx, my, cx + CARD_W - 14, cy + 2, 12, 12, "train_signal.screen.remove");
            if (aspects.size() < TrainSignalBlockEntity.MAX_ASPECTS) {
                hint(mx, my, cx + CARD_W - 14, cy + cardH() - 14, 12, 12, "train_signal.screen.duplicate");
            }

            if (current) {
                int pointerY = Mth.clamp(cy + 4, t + LIST_Y0 + 2, t + LIST_Y1 - 19);
                g.disableScissor();
                if (pointerY == cy + 4) {
                    sheet(g, l, pointerY, 185, 239, 21, 16);
                } else {
                    sheet(g, l, pointerY, 171, 239, 13, 16);
                }
                g.enableScissor(l + LIST_X0, t + LIST_Y0, l + LIST_X1, t + LIST_Y1);
            }

            y += cardH();
            if (i + 1 < aspects.size()) {
                sheet(g, cx + 4, t + y - off - 3, 23, 239, 11, 16);
                y += GAP;
            }
        }
        if (aspects.size() < TrainSignalBlockEntity.MAX_ASPECTS) {
            if (!aspects.isEmpty()) {
                y += 9;
            }
            sheet(g, l + 29, t + y - off, 34, 239, 11, 16);
            sheet(g, l + 43, t + y - off, 79, 239, 16, 16);
            hint(mx, my, l + 43, t + y - off, 16, 16, "train_signal.screen.add");
        }
    }

    private void drawDisplayRow(GuiGraphics g, TrainSignalHead head, TrainSignalAspect aspect, int lens, int cx, int cy,
                                int mx, int my, boolean hoverList) {
        LensColour[] options = head.colours(lens);
        int selected = Math.min(aspect.colour(lens), options.length - 1);
        LensColour current = options[selected];
        int dy = cy + DISP_Y;
        sheet(g, cx + 4, dy, 209, 239, 11, 16);
        // Arrows and the pill (Create's condition pill: left cap, stretched middle, right cap).
        sheet(g, cx + PILL_X0 - 8, dy + 4, 161, 247, 4, 8);
        sheet(g, cx + PILL_X1 + 4, dy + 4, 166, 247, 4, 8);
        sheet(g, cx + PILL_X0, dy, 116, 239, 6, 16);
        stretch(g, cx + PILL_X0 + 6, dy, PILL_X1 - PILL_X0 - 8, 16, 123, 239, 1, 16);
        sheet(g, cx + PILL_X1 - 2, dy, 144, 239, 2, 16);
        g.fill(cx + PILL_X0 + 7, dy + 2, cx + PILL_X0 + 19, dy + 14, 0xFF101010);
        face(g, cx + PILL_X0 + 7, dy + 2, 12, current, true);
        String label = font.plainSubstrByWidth(SignalLang.component("train_signal.colour." + current.key()).getString(), PILL_X1 - PILL_X0 - 30);
        g.drawString(font, label, cx + PILL_X0 + 23, dy + 4, 0xFFFFFFFF, true);
        boolean rowHover = hoverList && in(mx, my, cx + PILL_X0 - 10, dy, PILL_X1 - PILL_X0 + 20, 16);
        if (rowHover) {
            tooltip.add(SignalLang.component("train_signal.screen.colour", lampName(head, lens), SignalLang.component("train_signal.colour." + current.key())));
            tooltip.add(SignalLang.component("train_signal.screen.display_hint").withStyle(ChatFormatting.GRAY));
        }

        // Slider: a groove with a notch per display, a brass knob on the selected one.
        int sy = cy + SLIDER_Y;
        int x0 = cx + NOTCH_X0, x1 = cx + NOTCH_X0 + NOTCH_STEP * (options.length - 1);
        g.fill(x0 - 3, sy + 2, x1 + 4, sy + 6, 0xFF1C1C1C);
        g.fill(x0 - 2, sy + 3, x1 + 3, sy + 5, 0xFF3A3A3A);
        int hovered = -1;
        for (int k = 0; k < options.length; k++) {
            int nx = x0 + k * NOTCH_STEP;
            g.fill(nx, sy, nx + 1, sy + 2, options[k].argb);
            g.fill(nx, sy + 6, nx + 1, sy + 8, options[k].argb);
            if (hoverList && in(mx, my, nx - NOTCH_STEP / 2, sy - 2, NOTCH_STEP, 12)) {
                hovered = k;
            }
        }
        int kx = x0 + selected * NOTCH_STEP;
        g.fill(kx - 3, sy - 2, kx + 4, sy + 10, 0xFF1C1C1C);
        g.fill(kx - 2, sy - 1, kx + 3, sy + 9, 0xFFB98A2E);
        g.fill(kx - 2, sy - 1, kx + 3, sy + 1, 0xFFF0CF7A);
        g.fill(kx, sy + 2, kx + 1, sy + 6, 0xFF6B4A12);
        if (hovered >= 0) {
            tooltip.add(SignalLang.component("train_signal.colour." + options[hovered].key()));
            tooltip.add(SignalLang.component("train_signal.screen.display_hint").withStyle(ChatFormatting.GRAY));
        }
    }

    /** The display under {@code mx} on aspect {@code cy}'s slider (clamped), or -1 when off the slider. */
    private int notchAt(TrainSignalHead head, int lens, int cx, int cy, double mx, double my, boolean clampX) {
        int n = head.colours(lens).length;
        int sy = cy + SLIDER_Y;
        if (my < sy - 4 || my > sy + 12) {
            return -1;
        }
        double k = (mx - (cx + NOTCH_X0)) / NOTCH_STEP;
        if (!clampX && (k < -0.6 || k > n - 0.4)) {
            return -1;
        }
        return (int) Math.max(0, Math.min(n - 1, Math.round(k)));
    }

    /** The averaging window {@code step} places along {@link ServerTps#WINDOWS} from {@code seconds}, held at the ends. */
    private static int stepWindow(int seconds, int step) {
        int[] w = ServerTps.WINDOWS;
        int i = 0;
        while (i < w.length - 1 && w[i] < seconds) {
            i++;
        }
        return w[Math.max(0, Math.min(w.length - 1, i + step))];
    }

    /** Paired with a TPS monitor: ranges in whole TPS, no scan depth. */
    private boolean tpsPaired() {
        TrainSignalBlockEntity be = signal();
        return be != null && be.isTpsPaired();
    }

    private void centred(GuiGraphics g, String text, int x, int y) {
        g.drawString(font, text, x - font.width(text) / 2, y, 0xFFFFFFFF, true);
    }

    private void hint(int mx, int my, int x, int y, int w, int h, String key) {
        if (in(mx, my, x, y, w, h) && inList(mx, my)) {
            tooltip.add(SignalLang.component(key));
        }
    }

    private void renderMode(GuiGraphics g, TrainSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        int cx = l + CARD_X;
        int y = FIRST_Y;
        TrainSignalBlockEntity.Source[] sources = be.sources();
        for (TrainSignalBlockEntity.Source source : sources) {
            int cy = t + y - off;
            boolean selected = be.source() == source;
            card(g, cx, cy, CARD_W + 12, MODE_H, selected);
            int bx = cx + 8, by = cy + 6;
            boolean hover = inList(mx, my) && in(mx, my, cx, cy, CARD_W + 12, MODE_H);
            g.fill(bx, by, bx + 10, by + 10, hover ? 0xFFDDDDDD : 0xFF1C1C1C);
            g.fill(bx + 1, by + 1, bx + 9, by + 9, 0xFF3A3A3A);
            if (selected) {
                g.fill(bx + 2, by + 2, bx + 8, by + 8, 0xFF5FD35F);
            }
            g.drawString(font, SignalLang.component("train_signal.source." + source.key()), bx + 15, by + 1, 0xFFFFFFFF, true);
            Component detail = switch (source) {
                case REDSTONE -> be.readingLine(false);
                case CREATE -> be.readingLine(true);
                case MANUAL -> SignalLang.component("train_signal.screen.mode.manual", be.aspectLabel(be.manualIndex()));
                case COMPUTER -> SignalLang.component("train_signal.screen.mode.computer");
                case TPS -> be.tpsLine();
            };
            String text = font.plainSubstrByWidth(detail.getString(), CARD_W - 12);
            g.drawString(font, text, bx + 15, by + 13, selected ? 0xFFE0E0E0 : 0xFFA8A8A8, true);
            if (hover && font.width(detail) > CARD_W - 12) {
                tooltip.add(detail);
            }
            y += MODE_H + 6;
        }

        if (be.isTpsPaired()) {
            // Averaging window, laid out like the scan depth card.
            int cy = t + y - off;
            card(g, cx, cy, CARD_W + 12, MODE_H, false);
            g.drawString(font, SignalLang.component("train_signal.screen.tps_window_title"), cx + 8, cy + 7, 0xFFFFFFFF, true);
            int ax = cx + 120;
            sheet(g, ax, cy + 7, 161, 247, 4, 8);
            sheet(g, ax + 54, cy + 7, 166, 247, 4, 8);
            centred(g, SignalLang.component("train_signal.screen.tps_window_value", be.tpsWindow()).getString(), ax + 29, cy + 7);
            g.drawString(font, font.plainSubstrByWidth(SignalLang.component("train_signal.screen.tps_window_detail").getString(), CARD_W - 4),
                    cx + 8, cy + 19, 0xFFA8A8A8, true);
            if (inList(mx, my) && in(mx, my, ax - 4, cy + 2, 66, 16)) {
                tooltip.add(SignalLang.component("train_signal.screen.tps_window_value", be.tpsWindow()));
                tooltip.add(SignalLang.component("train_signal.screen.tps_window_hint").withStyle(ChatFormatting.GRAY));
            }
            if (inList(mx, my) && in(mx, my, cx, cy, 110, MODE_H)) {
                tooltip.add(SignalLang.component("train_signal.screen.tps_window_detail"));
            }
            cy += MODE_H + 6;
            for (FormattedCharSequence line : font.split(SignalLang.component("train_signal.screen.tps_map"), CARD_W)) {
                g.drawString(font, line, cx + 2, cy, 0xFFA0A0A0, true);
                cy += 10;
            }
            return;
        }

        // Scan depth.
        int cy = t + y - off;
        card(g, cx, cy, CARD_W + 12, MODE_H, false);
        g.drawString(font, SignalLang.component("train_signal.screen.range_title"), cx + 8, cy + 7, 0xFFFFFFFF, true);
        int ax = cx + 120;
        sheet(g, ax, cy + 7, 161, 247, 4, 8);
        sheet(g, ax + 54, cy + 7, 166, 247, 4, 8);
        centred(g, SignalLang.component("train_signal.screen.range_blocks", be.scanRange()).getString(), ax + 29, cy + 7);
        g.drawString(font, font.plainSubstrByWidth(SignalLang.component("train_signal.screen.range_detail").getString(), CARD_W - 4),
                cx + 8, cy + 19, 0xFFA8A8A8, true);
        if (inList(mx, my) && in(mx, my, ax - 4, cy + 2, 66, 16)) {
            tooltip.add(SignalLang.component("train_signal.screen.range_blocks", be.scanRange()));
            tooltip.add(SignalLang.component("train_signal.screen.range_hint").withStyle(ChatFormatting.GRAY));
        }
        y += MODE_H + 6;

        // How things match.
        cy = t + y - off;
        List<FormattedCharSequence> lines = new ArrayList<>(font.split(SignalLang.component("train_signal.screen.create_map",
                TrainSignalBlockEntity.CREATE_GREEN, TrainSignalBlockEntity.CREATE_YELLOW, TrainSignalBlockEntity.CREATE_RED), CARD_W));
        lines.addAll(font.split(SignalLang.component("train_signal.screen.first_match"), CARD_W));
        for (FormattedCharSequence line : lines) {
            g.drawString(font, line, cx + 2, cy, 0xFFA0A0A0, true);
            cy += 10;
        }
    }

    private void renderBar(GuiGraphics g, TrainSignalBlockEntity be, int mx, int my) {
        int l = left(), t = top();
        button(g, l + TAB_ASPECTS_X, t + BAR_Y, AllIcons.I_WHITELIST, tab == 0, false, mx, my);
        button(g, l + TAB_MODE_X, t + BAR_Y, AllIcons.I_TARGET, tab == 1, false, mx, my);
        button(g, l + DONE_X, t + BAR_Y, AllIcons.I_CONFIRM, false, false, mx, my);
        if (in(mx, my, l + TAB_ASPECTS_X, t + BAR_Y, 18, 18)) {
            tooltip.add(SignalLang.component("train_signal.screen.tab.aspects"));
        }
        if (in(mx, my, l + TAB_MODE_X, t + BAR_Y, 18, 18)) {
            tooltip.add(SignalLang.component("train_signal.screen.tab.mode"));
        }
        if (in(mx, my, l + DONE_X, t + BAR_Y, 18, 18)) {
            tooltip.add(SignalLang.component("traffic_signal.screen.done"));
        }
        MutableComponent status = SignalLang.component("train_signal.goggles.aspect", be.aspectLabel(be.current()),
                SignalLang.component("train_signal.source." + be.source().key()));
        if (!be.isPowered()) {
            status = SignalLang.component("traffic_signal.screen.no_power", status);
        }
        int x0 = l + TAB_MODE_X + 24, x1 = l + DONE_X - 4;
        List<FormattedCharSequence> lines = font.split(status, x1 - x0);
        int sy = t + BAR_Y + (lines.size() > 1 ? 0 : 5);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.drawString(font, lines.get(i), x0, sy + i * 9, be.isPowered() ? TEXT_DARK : 0xFF9A2A20, false);
        }
    }

    // --- input -----------------------------------------------------------------------

    private void send(int op, int index, int value) {
        PacketDistributor.sendToServer(TrainSignalEditPacket.of(pos, op, index, value));
    }

    private void click() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void startEditing(TrainSignalBlockEntity be, int index, int x, int y) {
        finishEditing(true);
        editing = index;
        nameBox = new EditBox(font, x, y, NAME_W + 30, 12, Component.empty());
        nameBox.setMaxLength(TrainSignalAspect.MAX_NAME);
        nameBox.setValue(be.aspects().get(index).name());
        nameBox.setBordered(true);
        addWidget(nameBox);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void finishEditing(boolean commit) {
        if (nameBox == null) {
            return;
        }
        if (commit && editing >= 0) {
            PacketDistributor.sendToServer(new TrainSignalEditPacket(pos, TrainSignalEditPacket.NAME, editing, 0, nameBox.getValue()));
        }
        removeWidget(nameBox);
        nameBox = null;
        editing = -1;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (nameBox != null) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                finishEditing(true);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                finishEditing(false);
                return true;
            }
            nameBox.keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (nameBox != null) {
            return nameBox.charTyped(c, modifiers);
        }
        return super.charTyped(c, modifiers);
    }

    @Override
    public void onClose() {
        finishEditing(true);
        super.onClose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int buttonId) {
        TrainSignalBlockEntity be = signal();
        if (nameBox != null) {
            if (nameBox.isMouseOver(mx, my)) {
                return nameBox.mouseClicked(mx, my, buttonId);
            }
            finishEditing(true);
        }
        if (be == null) {
            return super.mouseClicked(mx, my, buttonId);
        }
        int l = left(), t = top();
        if (in(mx, my, l + TAB_ASPECTS_X, t + BAR_Y, 18, 18)) {
            tab = 0;
            scroll = 0;
            click();
            return true;
        }
        if (in(mx, my, l + TAB_MODE_X, t + BAR_Y, 18, 18)) {
            tab = 1;
            scroll = 0;
            click();
            return true;
        }
        if (in(mx, my, l + DONE_X, t + BAR_Y, 18, 18)) {
            click();
            onClose();
            return true;
        }
        if (!inList(mx, my)) {
            return super.mouseClicked(mx, my, buttonId);
        }
        return tab == 0 ? clickAspects(be, mx, my, buttonId) : clickMode(be, mx, my);
    }

    private boolean clickAspects(TrainSignalBlockEntity be, double mx, double my, int buttonId) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        List<TrainSignalAspect> aspects = be.aspects();
        int step = hasShiftDown() ? 5 : 1;
        int y = FIRST_Y;
        for (int i = 0; i < aspects.size(); i++) {
            int cx = l + CARD_X, cy = t + y - off;
            TrainSignalAspect aspect = aspects.get(i);
            TrainSignalHead head = be.head();
            int[] lensX = lensX(head);
            for (int lamp = 0; lamp < head.lensCount(); lamp++) {
                if (in(mx, my, cx + lensX[lamp], cy + LAMP_Y, 16, 16)) {
                    Mode mode = buttonId == 1 ? aspect.lamp(lamp).previous() : aspect.lamp(lamp).next();
                    send(TrainSignalEditPacket.LAMP, i, lamp * 3 + mode.ordinal());
                    click();
                    return true;
                }
                int options = head.colours(lamp).length;
                if (options > 1 && !head.usesSlider(lamp) && in(mx, my, cx + lensX[lamp] + 17, cy + LAMP_Y, 5, 16)) {
                    int colour = Math.floorMod(aspect.colour(lamp) + (buttonId == 1 ? -1 : 1), options);
                    send(TrainSignalEditPacket.COLOUR, i, lamp * 16 + colour);
                    click();
                    return true;
                }
            }
            int sliderLens = sliderLens(head);
            if (sliderLens >= 0) {
                int options = head.colours(sliderLens).length;
                int dy = cy + DISP_Y;
                int selected = aspect.colour(sliderLens);
                int next = -1;
                if (in(mx, my, cx + PILL_X0 - 10, dy, 10, 16)) {
                    next = Math.floorMod(selected - 1, options);
                } else if (in(mx, my, cx + PILL_X1 + 1, dy, 10, 16)) {
                    next = Math.floorMod(selected + 1, options);
                } else if (in(mx, my, cx + PILL_X0, dy, PILL_X1 - PILL_X0, 16)) {
                    next = Math.floorMod(selected + (buttonId == 1 ? -1 : 1), options);
                } else {
                    int notch = notchAt(head, sliderLens, cx, cy, mx, my, false);
                    if (notch >= 0) {
                        dragAspect = i;
                        next = notch;
                    }
                }
                if (next >= 0) {
                    if (next != selected) {
                        send(TrainSignalEditPacket.COLOUR, i, sliderLens * 16 + next);
                        lastNotch = next;
                    }
                    click();
                    return true;
                }
            }
            if (in(mx, my, cx + NAME_X - 2, cy + 3, NAME_W + 4, 18)) {
                startEditing(be, i, cx + NAME_X - 2, cy + 6);
                click();
                return true;
            }
            int ry = cy + ROW2_Y;
            if (in(mx, my, cx + MIN_L - 4, ry + 2, 12, 16)) {
                send(TrainSignalEditPacket.MIN, i, aspect.min() - step);
                click();
                return true;
            }
            if (in(mx, my, cx + MIN_R - 4, ry + 2, 12, 16)) {
                send(TrainSignalEditPacket.MIN, i, aspect.min() + step);
                click();
                return true;
            }
            if (in(mx, my, cx + MAX_L - 4, ry + 2, 12, 16)) {
                send(TrainSignalEditPacket.MAX, i, aspect.max() - step);
                click();
                return true;
            }
            if (in(mx, my, cx + MAX_R - 4, ry + 2, 12, 16)) {
                send(TrainSignalEditPacket.MAX, i, aspect.max() + step);
                click();
                return true;
            }
            if (in(mx, my, cx + SHOW_X, ry - 1, 18, 18)) {
                send(TrainSignalEditPacket.SHOW, i, 0);
                click();
                return true;
            }
            if (in(mx, my, cx + CARD_W - 14, cy + 2, 12, 12)) {
                send(TrainSignalEditPacket.REMOVE, i, 0);
                click();
                return true;
            }
            if (aspects.size() < TrainSignalBlockEntity.MAX_ASPECTS && in(mx, my, cx + CARD_W - 14, cy + cardH() - 14, 12, 12)) {
                send(TrainSignalEditPacket.DUPLICATE, i, 0);
                click();
                return true;
            }
            if (i > 0 && in(mx, my, cx + CARD_W, cy + 8, 12, 12)) {
                send(TrainSignalEditPacket.MOVE_UP, i, 0);
                click();
                return true;
            }
            if (i < aspects.size() - 1 && in(mx, my, cx + CARD_W, cy + 22, 12, 12)) {
                send(TrainSignalEditPacket.MOVE_DOWN, i, 0);
                click();
                return true;
            }
            y += cardH() + (i + 1 < aspects.size() ? GAP : 0);
        }
        if (aspects.size() < TrainSignalBlockEntity.MAX_ASPECTS) {
            if (!aspects.isEmpty()) {
                y += 9;
            }
            if (in(mx, my, l + 43, t + y - off, 16, 16)) {
                send(TrainSignalEditPacket.ADD, 0, 0);
                click();
                return true;
            }
        }
        return false;
    }

    private boolean clickMode(TrainSignalBlockEntity be, double mx, double my) {
        int l = left(), t = top();
        int off = (int) Math.round(scroll);
        int cx = l + CARD_X;
        int y = FIRST_Y;
        for (TrainSignalBlockEntity.Source source : be.sources()) {
            if (in(mx, my, cx, t + y - off, CARD_W + 12, MODE_H)) {
                send(TrainSignalEditPacket.SOURCE, 0, source.ordinal());
                click();
                return true;
            }
            y += MODE_H + 6;
        }
        int ax = cx + 120, cy = t + y - off;
        if (be.isTpsPaired()) {
            int step = in(mx, my, ax - 4, cy + 2, 12, 16) ? -1 : in(mx, my, ax + 50, cy + 2, 12, 16) ? 1 : 0;
            if (step != 0) {
                send(TrainSignalEditPacket.TPS_WINDOW, 0, stepWindow(be.tpsWindow(), step));
                click();
                return true;
            }
            return false;
        }
        if (in(mx, my, ax - 4, cy + 2, 12, 16)) {
            send(TrainSignalEditPacket.RANGE, 0, be.scanRange() - (hasShiftDown() ? 5 : 1));
            click();
            return true;
        }
        if (in(mx, my, ax + 50, cy + 2, 12, 16)) {
            send(TrainSignalEditPacket.RANGE, 0, be.scanRange() + (hasShiftDown() ? 5 : 1));
            click();
            return true;
        }
        return false;
    }

    /** The aspect whose display slider is being dragged, or -1. */
    private int dragAspect = -1;
    private int lastNotch = -1;

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        TrainSignalBlockEntity be = signal();
        if (dragAspect >= 0 && be != null && dragAspect < be.aspects().size()) {
            TrainSignalHead head = be.head();
            int lens = sliderLens(head);
            int cy = top() + FIRST_Y + dragAspect * (cardH() + GAP) - (int) Math.round(scroll);
            int notch = lens < 0 ? -1 : notchAt(head, lens, left() + CARD_X, cy, mx, cy + SLIDER_Y + 4, true);
            if (notch >= 0 && notch != lastNotch) {
                lastNotch = notch;
                send(TrainSignalEditPacket.COLOUR, dragAspect, lens * 16 + notch);
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragAspect = -1;
        lastNotch = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        TrainSignalBlockEntity be = signal();
        if (be != null && inList(mx, my)) {
            int l = left(), t = top();
            int off = (int) Math.round(scroll);
            int dir = scrollY > 0 ? 1 : -1;
            if (tab == 0) {
                int y = FIRST_Y;
                List<TrainSignalAspect> aspects = be.aspects();
                for (int i = 0; i < aspects.size(); i++) {
                    int cx = l + CARD_X, ry = t + y - off + ROW2_Y;
                    int sliderLens = sliderLens(be.head());
                    int cardY = ry - ROW2_Y;
                    if (sliderLens >= 0 && in(mx, my, cx + PILL_X0 - 10, cardY + DISP_Y, PILL_X1 - PILL_X0 + 20, SLIDER_Y - DISP_Y + 12)) {
                        int options = be.head().colours(sliderLens).length;
                        send(TrainSignalEditPacket.COLOUR, i, sliderLens * 16 + Math.floorMod(aspects.get(i).colour(sliderLens) - dir, options));
                        return true;
                    }
                    if (in(mx, my, cx + MIN_L - 4, ry + 2, MIN_R - MIN_L + 12, 16)) {
                        send(TrainSignalEditPacket.MIN, i, aspects.get(i).min() + dir);
                        return true;
                    }
                    if (in(mx, my, cx + MAX_L - 4, ry + 2, MAX_R - MAX_L + 12, 16)) {
                        send(TrainSignalEditPacket.MAX, i, aspects.get(i).max() + dir);
                        return true;
                    }
                    y += cardH() + GAP;
                }
            } else {
                int cy = t + FIRST_Y + be.sources().length * (MODE_H + 6) - off;
                if (in(mx, my, l + CARD_X + 116, cy + 2, 66, 16)) {
                    if (be.isTpsPaired()) {
                        send(TrainSignalEditPacket.TPS_WINDOW, 0, stepWindow(be.tpsWindow(), dir));
                    } else {
                        send(TrainSignalEditPacket.RANGE, 0, be.scanRange() + dir);
                    }
                    return true;
                }
            }
            finishEditing(true);
            scroll -= scrollY * 14;
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }
}
