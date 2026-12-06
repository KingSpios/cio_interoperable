package com.cio.createinteroperable.letterino.client;

import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.letterino.LetterinoGlow.Power;
import com.cio.createinteroperable.ui.client.CreateStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.cio.createinteroperable.letterino.Letterino;
import com.cio.createinteroperable.letterino.LetterinoBlockEntity;
import com.cio.createinteroperable.letterino.LetterinoEditPacket;
import com.cio.createinteroperable.letterino.LetterinoFlow;
import com.cio.createinteroperable.letterino.LetterinoFont;
import com.cio.createinteroperable.letterino.LetterinoGlow;
import com.cio.createinteroperable.letterino.LetterinoSettings;

/**
 * The control screen of a Letterino panel, in the Create-style family ({@link CreateStyle}), on a frame
 * 96 px wider and 36 px taller than the schedule's.
 *
 * <ul>
 *   <li><b>Header</b>: slate while lit, amber browning out, red over-voltage, grey off; the tag says how
 *   long the panel is (and the row, when the panel is only part of it).</li>
 *   <li><b>Preview</b> (sunken panel): the panel's face in its true proportions (block seams drawn
 *   faintly), with the letters placed by {@link LetterinoFlow} exactly as the world renderer places
 *   them, in the font, colour and glow chosen.</li>
 *   <li><b>Text tab</b>: the text (a green-glass field like the phones'), 16 colour chips, glow mode
 *   (steady / blink / wave), the ON / night / day / OFF switch and a 1-4 speed slider.</li>
 *   <li><b>Font tab</b>: eight font tiles, each name set in its own face (the ones this client cannot
 *   draw are set in the Minecraft font with a red lamp), bold and italic keys, the font's credit.</li>
 *   <li><b>Layout tab</b>: block perfect / auto fit, letter size or sign height (1-3), shrink / scroll,
 *   alignment, and the panel's length: free (to the row's end) or locked at N blocks.</li>
 *   <li><b>Sign tab</b>: the backing (none, planks, wool + its colour, iron) and both sides.</li>
 *   <li><b>Footer</b>: supply state and voltage.</li>
 * </ul>
 * Every change is sent at once, to the whole panel.
 */
public class LetterinoScreen extends Screen {
    /** Text on the schedule entry card's grey: white, no shadow (the user's rule for the card grey). */
    private static final int TEXT_DARK = 0xFFFFFFFF;
    /** Extra frame width and height (keep even): room for four tabs and eight font tiles. */
    private static final int EXTRA_W = 96, EXTRA = 36;
    private static final int PREVIEW_Y0 = 18, PREVIEW_Y1 = 56;
    private static final int TAB_Y = 59, TAB_W = 60, TAB_H = 13, TABS = 4;
    private static final int CARD_X = 18, CARD_Y = 72, CARD_W = 215 + EXTRA_W, CARD_H = 116 + EXTRA;
    /** Content runs from this card-relative x to {@code CARD_W - PAD}. */
    private static final int PAD = 9;
    /** Keys are this tall. */
    private static final int KEY_H = 16;
    private static final int TAB_TEXT = 0, TAB_FONT = 1, TAB_LAYOUT = 2, TAB_SIGN = 3;
    private static final int WARN_INK = 0xFFFF9A8A;

    private static int rememberedTab;

    private final BlockPos pos;
    private final LetterinoSettings s = new LetterinoSettings();
    private int tab = rememberedTab;
    /** The panel length wanted while locked. */
    private int lockLength;
    private EditBox textBox;
    private final List<Component> tooltip = new ArrayList<>();
    private int l, t;
    private double time;
    private boolean draggingSpeed;

    LetterinoScreen(BlockPos pos) {
        super(Component.translatable("block.createinteroperable.letterino"));
        this.pos = pos;
        LetterinoBlockEntity be = be();
        if (be != null) {
            s.set(be.settings());
            lockLength = be.panelLength();
        } else {
            lockLength = 1;
        }
    }

    @Nullable
    private LetterinoBlockEntity be() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof LetterinoBlockEntity be ? be : null;
    }

    @Override
    protected void init() {
        l = (width - CreateStyle.BG_W - EXTRA_W) / 2;
        t = (height - CreateStyle.frameHeight(EXTRA)) / 2;
        textBox = new EditBox(font, l + CARD_X + PAD, t + CARD_Y + TX_Y + 4, CARD_W - 2 * PAD, 12, Component.empty());
        textBox.setBordered(false);
        textBox.setMaxLength(LetterinoSettings.MAX_TEXT);
        textBox.setTextColor(CreateStyle.GLASS_TEXT);
        textBox.setHint(Lang.component("letterino.screen.hint").withColor(CreateStyle.GLASS_HINT));
        textBox.setValue(s.text);
        textBox.setResponder(value -> {
            if (!value.equals(s.text)) {
                s.text = value;
                send();
            }
        });
        addRenderableWidget(textBox);
        if (tab == TAB_TEXT) {
            setInitialFocus(textBox);
        }
        applyTab();
    }

    private void applyTab() {
        textBox.visible = tab == TAB_TEXT;
        textBox.setEditable(tab == TAB_TEXT);
        if (tab != TAB_TEXT) {
            textBox.setFocused(false);
        }
    }

    private void send() {
        PacketDistributor.sendToServer(new LetterinoEditPacket(pos, s.copy().clamp(), Math.max(1, lockLength)));
    }

    // --- state ----------------------------------------------------------------------------------

    private Power power() {
        LetterinoBlockEntity be = be();
        return be != null ? be.power() : Power.OFF;
    }

    private int panel() {
        LetterinoBlockEntity be = be();
        return be != null ? be.panelLength() : 1;
    }

    private int row() {
        LetterinoBlockEntity be = be();
        return be != null ? be.chainLength() : 1;
    }

    /** Blocks from the panel's start to the row's end: the longest the panel can be locked to. */
    private int rest() {
        LetterinoBlockEntity be = be();
        return be != null ? Math.max(1, be.chainLength() - be.panelStart()) : 1;
    }

    private int headroom() {
        LetterinoBlockEntity be = be();
        return be != null ? be.headroom() : 1;
    }

    private int maxSize() {
        return LetterinoFlow.maxSize(s, panel(), headroom());
    }

    @Override
    public void tick() {
        super.tick();
        time += 1;
        if (be() == null) {
            onClose();
            return;
        }
        if (resync > 0) {
            resync--;
            s.locked = be().settings().locked;
        }
        if (!s.locked) {
            lockLength = panel();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // no world blur in CIO screens
    }

    // --- drawing --------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        tooltip.clear();
        double now = time + partial;
        Power power = power();
        LetterinoBlockEntity be = be();

        CreateStyle.frame(g, l, t, EXTRA_W, EXTRA);
        CreateStyle.Header header = switch (power) {
            case ON -> CreateStyle.Header.SLATE;
            case BROWN -> CreateStyle.Header.AMBER;
            case OVER -> CreateStyle.Header.RED;
            default -> CreateStyle.Header.GRAY;
        };
        String tag = panel() < row() ? Lang.component("letterino.screen.panel_tag", panel(), row()).getString()
                : Lang.component("letterino.screen.chain", row()).getString();
        CreateStyle.header(g, font, l, t, EXTRA_W, header, title, tag);

        drawPreview(g, now);
        String[] tabs = {Lang.component("letterino.tab.text").getString(), Lang.component("letterino.tab.font").getString(),
                Lang.component("letterino.tab.layout").getString(), Lang.component("letterino.tab.sign").getString()};
        CreateStyle.entryCard(g, l + CARD_X, t + CARD_Y, CARD_W, CARD_H, 3);
        CreateStyle.tabs(g, font, l + 20, t + TAB_Y, TAB_W, TAB_H, tabs, tab, mx, my, TEXT_DARK, false);
        switch (tab) {
            case TAB_FONT -> drawFontTab(g, mx, my);
            case TAB_LAYOUT -> drawLayoutTab(g, mx, my);
            case TAB_SIGN -> drawSignTab(g, mx, my);
            default -> drawTextTab(g, mx, my);
        }

        int lamp = switch (power) {
            case ON -> CreateStyle.LAMP_GREEN;
            case BROWN -> CreateStyle.LAMP_AMBER;
            case OVER -> CreateStyle.LAMP_RED;
            default -> CreateStyle.LAMP_OFF;
        };
        CreateStyle.footer(g, font, l, t, EXTRA_W, EXTRA, lamp, statusLine(be), CreateStyle.STATUS_X1 + EXTRA_W, mx, my);
        super.render(g, mx, my, partial);

        if (CreateStyle.overDone(mx, my, l, t, EXTRA_W, EXTRA)) {
            tooltip.add(Lang.component("letterino.screen.done"));
        }
        if (!tooltip.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            g.renderComponentTooltip(font, tooltip, mx, my);
            g.pose().popPose();
        }
    }

    private Component statusLine(@Nullable LetterinoBlockEntity be) {
        Power power = power();
        int volts = be != null ? Math.round(be.chainVolts()) : 0;
        if (be != null && be.held()) {
            return Lang.component("letterino.status.held", Lang.component("letterino.switch.name." + s.sw.name().toLowerCase(Locale.ROOT)));
        }
        return switch (power) {
            case ON -> Lang.component("letterino.status.on", volts, be != null ? be.fedCount() : 0, row());
            case BROWN -> Lang.component("letterino.status.brown", volts);
            case OVER -> Lang.component("letterino.status.over", volts, (int) LetterinoBlockEntity.MAX_VOLTS);
            default -> Lang.component("letterino.status.off", (int) LetterinoBlockEntity.MIN_VOLTS);
        };
    }

    /** The panel's face in its true proportions, lettered exactly as the world renderer letters it. */
    private void drawPreview(GuiGraphics g, double now) {
        int x0 = l + CARD_X, y0 = t + PREVIEW_Y0;
        int w = CARD_W, h = PREVIEW_Y1 - PREVIEW_Y0;
        CreateStyle.sunken(g, x0, y0, x0 + w, y0 + h);
        int panel = panel();
        LetterinoFonts.MeasuredFont mf = LetterinoFonts.measure(s.font, s.bold, s.italic);
        double phase = now * 0.5 * s.speed;
        LetterinoFlow.Result r = LetterinoFlow.compute(s, panel, headroom(), mf, (int) (phase / 8.0));
        int rows = r.rows();
        float p = Math.min((w - 12F) / panel, (h - 8F) / rows);
        int bw = Math.round(panel * p), bh = Math.round(rows * p);
        int bx = x0 + (w - bw) / 2, by = y0 + (h - bh) / 2;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF0C0C0E);
        g.fill(bx, by, bx + bw, by + bh, 0xFF17171A);
        for (int c = 1; c < panel && p >= 3F; c++) {
            int sx = bx + Math.round(c * p);
            g.fill(sx, by, sx + 1, by + bh, 0xFF222226);
        }
        for (int c = 1; c < rows; c++) {
            int sy = by + Math.round(c * p);
            g.fill(bx, sy, bx + bw, sy + 1, 0xFF222226);
        }
        if (s.text.isEmpty()) {
            CreateStyle.fitCentered(g, font, Lang.component("letterino.screen.empty").getString(), x0 + w / 2.0, y0 + (h - 8) / 2.0,
                    w - 12, CreateStyle.DIM, false);
            return;
        }
        int rgb = s.rgb();
        for (LetterinoFlow.Glyph gl : r.glyphs()) {
            float b = Math.max(0.1F, LetterinoGlow.brightness(Power.ON, s.mode, gl.slot(), phase, now));
            g.pose().pushPose();
            g.pose().translate(bx + gl.x() * p, by + bh - gl.y() * p, 0F);
            g.pose().scale(gl.sx() * p, gl.sy() * p, 1F);
            g.drawString(font, LetterinoFonts.glyph(gl.ch(), mf.style()), 0, 0, 0xFF000000 | scaled(rgb, b), false);
            g.pose().popPose();
        }
    }

    private static int scaled(int rgb, float level) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * level));
        int gr = Math.min(255, (int) ((rgb >> 8 & 255) * level));
        int b = Math.min(255, (int) ((rgb & 255) * level));
        return r << 16 | gr << 8 | b;
    }

    private void label(GuiGraphics g, String key, int x, int y) {
        CreateStyle.fitLeft(g, font, Lang.component(key).getString(), l + CARD_X + x, t + CARD_Y + y, CARD_W - PAD - x, TEXT_DARK, false);
    }

    private boolean in(double mx, double my, int x, int y, int w, int h) {
        return CreateStyle.in(mx, my, l + CARD_X + x, t + CARD_Y + y, w, h);
    }

    /** A row of schedule condition boxes, one per choice; returns the hovered one or -1. */
    private int segments(GuiGraphics g, int x, int y, int cellW, int pitch, String[] labels, int selected, int mx, int my) {
        int ax = l + CARD_X + x, ay = t + CARD_Y + y;
        int hovered = -1;
        for (int i = 0; i < labels.length; i++) {
            boolean hover = in(mx, my, x + i * pitch, y, cellW, KEY_H);
            if (hover) {
                hovered = i;
            }
            CreateStyle.pill(g, font, ax + i * pitch, ay, cellW, KEY_H, labels[i], i == selected, hover, 0);
        }
        return hovered;
    }

    private int segmentAt(double mx, double my, int x, int y, int cellW, int pitch, int count) {
        for (int i = 0; i < count; i++) {
            if (in(mx, my, x + i * pitch, y, cellW, KEY_H)) {
                return i;
            }
        }
        return -1;
    }

    private static String[] names(String prefix, String... ids) {
        String[] out = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            out[i] = Lang.component(prefix + ids[i]).getString();
        }
        return out;
    }

    // --- text tab -------------------------------------------------------------------------------

    private static final int TX_LABEL = 6, TX_Y = 17, COL_LABEL = 42, COL_Y = 53, MODE_LABEL = 74, MODE_Y = 85;
    private static final int SPEED_LABEL = 108, SPEED_Y = 119;
    private static final int CHIP_W = 14, CHIP_H = 14, CHIP_PITCH = 16;
    private static final int MODE_W = 44, MODE_PITCH = 46;
    /** The speed slider: x of notch 1 and the spacing of the notches (card-relative). */
    private static final int SLIDER_X = 16, SLIDER_STEP = 36;
    /** The ON / night / day / OFF switch: x of its first cell and the cell pitch. */
    private static final int SW_X = 163, SW_CELL = 29;

    private int sliderX() {
        return l + CARD_X + SLIDER_X;
    }

    private void drawTextTab(GuiGraphics g, int mx, int my) {
        label(g, "letterino.screen.text", PAD, TX_LABEL);
        CreateStyle.glass(g, l + CARD_X + 6, t + CARD_Y + TX_Y, l + CARD_X + CARD_W - 6, t + CARD_Y + TX_Y + 20, textBox.isFocused());
        label(g, "letterino.screen.colour", PAD, COL_LABEL);
        for (int i = 0; i < 16; i++) {
            int cx = l + CARD_X + PAD + i * CHIP_PITCH, cy = t + CARD_Y + COL_Y;
            boolean hover = CreateStyle.in(mx, my, cx, cy, CHIP_W, CHIP_H);
            chip(g, cx, cy, LetterinoSettings.PALETTE[i], i == s.colour, hover);
            if (hover) {
                tooltip.add(Component.translatable("color.minecraft." + DyeColor.byId(i).getName()));
            }
        }
        label(g, "letterino.screen.mode", PAD, MODE_LABEL);
        if (segments(g, PAD, MODE_Y, MODE_W, MODE_PITCH, names("letterino.mode.", "steady", "blink", "wave"), s.mode.ordinal(), mx, my) >= 0) {
            tooltip.add(Lang.component("letterino.tip.mode"));
        }
        label(g, "letterino.screen.switch", SW_X, MODE_LABEL);
        String[] sw = {"on", "night", "day", "off"};
        int hover = segments(g, SW_X, MODE_Y, SW_CELL - 1, SW_CELL, names("letterino.switch.", sw), s.sw.ordinal(), mx, my);
        if (hover >= 0) {
            tooltip.add(Lang.component("letterino.switch.name." + sw[hover]));
            tooltip.add(Lang.component("letterino.tip.switch"));
        }
        drawSpeed(g, mx, my);
    }

    private void drawSpeed(GuiGraphics g, int mx, int my) {
        int y = t + CARD_Y + SPEED_Y;
        label(g, "letterino.screen.speed", PAD, SPEED_LABEL);
        int x0 = sliderX();
        int track = 3 * SLIDER_STEP;
        CreateStyle.sunken(g, x0 - 8, y, x0 + track + 8, y + 16);
        g.fill(x0, y + 7, x0 + track, y + 9, 0xFF0C0C0E);
        for (int i = 0; i < 4; i++) {
            int nx = x0 + i * SLIDER_STEP;
            g.fill(nx, y + 3, nx + 1, y + 13, i < s.speed ? CreateStyle.BRIGHT : CreateStyle.DIM);
            g.drawString(font, String.valueOf(i + 1), nx - 2, y + 18, TEXT_DARK, false);
        }
        int tx = x0 + (s.speed - 1) * SLIDER_STEP;
        boolean hover = CreateStyle.in(mx, my, x0 - 8, y, track + 16, 16) || draggingSpeed;
        g.fill(tx - 3, y + 2, tx + 4, y + 14, 0xFF19181A);
        g.fill(tx - 2, y + 3, tx + 3, y + 13, hover ? 0xFFF4F2EE : 0xFFDCDAD6);
        g.fill(tx - 2, y + 11, tx + 3, y + 13, 0xFF9A9894);
        if (CreateStyle.in(mx, my, x0 - 8, y, track + 16, 16 + 10)) {
            tooltip.add(Lang.component("letterino.tip.speed"));
        }
    }

    private void chip(GuiGraphics g, int x, int y, int rgb, boolean selected, boolean hover) {
        g.fill(x - 1, y - 1, x + CHIP_W + 1, y + CHIP_H + 1, selected ? 0xFFFFFFFF : hover ? 0xFFB0B0B8 : 0xFF1E1E20);
        g.fill(x, y, x + CHIP_W, y + CHIP_H, 0xFF000000 | rgb);
        g.fill(x, y + CHIP_H - 2, x + CHIP_W, y + CHIP_H, 0x33000000);
    }

    // --- font tab -------------------------------------------------------------------------------

    private static final int FONT_LABEL = 6, TILE_Y = 17, TILE_W = 70, TILE_H = 28, TILE_PITCH_X = 74, TILE_PITCH_Y = 32;
    private static final int STYLE_LABEL = 84, STYLE_Y = 95, STYLE_W = 70, CREDIT_X = 166, BLUR_Y = 115, NOTE_Y = 136;

    private void drawFontTab(GuiGraphics g, int mx, int my) {
        label(g, "letterino.screen.font", PAD, FONT_LABEL);
        LetterinoFont[] fonts = LetterinoFont.values();
        int gx = l + CARD_X + PAD, gy = t + CARD_Y + TILE_Y;
        for (int i = 0; i < fonts.length; i++) {
            LetterinoFont f = fonts[i];
            int x = gx + (i % 4) * TILE_PITCH_X, y = gy + (i / 4) * TILE_PITCH_Y;
            boolean hover = CreateStyle.in(mx, my, x, y, TILE_W, TILE_H);
            boolean chosen = s.font == f;
            boolean drawable = LetterinoFonts.drawable(f);
            CreateStyle.plate(g, x, y, TILE_W, TILE_H, chosen, hover);
            sample(g, f.family, f, x + 4, y + 4, TILE_W - 8, TILE_H - 8, chosen ? 0xFFFFFFFF : CreateStyle.BRIGHT);
            if (!drawable) {
                CreateStyle.lamp(g, x + TILE_W - 7, y + 3, 4, CreateStyle.LAMP_RED, true);
            }
            if (hover) {
                tooltip.add(Lang.component(f.key()));
                tooltip.add(Lang.component("letterino.font.credit." + f.id));
                if (!drawable) {
                    tooltip.add(Lang.component("letterino.tip.font_missing"));
                }
            }
        }
        label(g, "letterino.screen.style", PAD, STYLE_LABEL);
        int bx = l + CARD_X + PAD, ix = bx + TILE_PITCH_X, y = t + CARD_Y + STYLE_Y;
        boolean boldHover = CreateStyle.in(mx, my, bx, y, STYLE_W, KEY_H);
        boolean italicHover = CreateStyle.in(mx, my, ix, y, STYLE_W, KEY_H);
        CreateStyle.pill(g, font, bx, y, STYLE_W, KEY_H, Lang.component("letterino.screen.bold").getString(), s.bold, boldHover, 16);
        CreateStyle.lamp(g, bx + 8, y + 5, 6, CreateStyle.LAMP_GREEN, s.bold);
        CreateStyle.pill(g, font, ix, y, STYLE_W, KEY_H, Lang.component("letterino.screen.italic").getString(), s.italic, italicHover, 16);
        CreateStyle.lamp(g, ix + 8, y + 5, 6, CreateStyle.LAMP_GREEN, s.italic);
        if (boldHover || italicHover) {
            tooltip.add(Lang.component("letterino.tip.style"));
        }
        int blurY = t + CARD_Y + BLUR_Y, blurW = CARD_W - 2 * PAD;
        boolean blurHover = CreateStyle.in(mx, my, bx, blurY, blurW, KEY_H);
        CreateStyle.pill(g, font, bx, blurY, blurW, KEY_H, Lang.component("letterino.screen.neon_blur").getString(), s.neonBlur, blurHover, 16);
        CreateStyle.lamp(g, bx + 8, blurY + 5, 6, CreateStyle.LAMP_GREEN, s.neonBlur);
        if (blurHover) {
            tooltip.add(Lang.component("letterino.tip.neon_blur"));
        }
        label(g, "letterino.screen.credit", CREDIT_X, STYLE_LABEL);
        CreateStyle.fitLeft(g, font, Lang.component("letterino.font.credit." + s.font.id).getString(), l + CARD_X + CREDIT_X,
                t + CARD_Y + STYLE_Y + 4, CARD_W - PAD - CREDIT_X, TEXT_DARK, false);
        boolean missing = !LetterinoFonts.drawable(s.font);
        Component note = missing ? Lang.component("letterino.screen.font_missing", Lang.component(s.font.key()))
                : Lang.component("letterino.screen.font_note");
        CreateStyle.fitLeft(g, font, note.getString(), l + CARD_X + PAD, t + CARD_Y + NOTE_Y, CARD_W - 2 * PAD, missing ? WARN_INK : TEXT_DARK, false);
    }

    /** {@code text} in {@code f} (or the Minecraft font where this client cannot draw it), as big as fits the box, centred on its capitals. */
    private void sample(GuiGraphics g, String text, LetterinoFont f, int x, int y, int w, int h, int colour) {
        LetterinoFonts.MeasuredFont mf = LetterinoFonts.measure(f, false, false);
        LetterinoFont used = mf.font();
        float advance = 0F;
        for (int i = 0; i < text.length(); i++) {
            advance += mf.advance(text.charAt(i));
        }
        float ink = Math.max(1F, advance - used.trailing);
        float top = LetterinoFont.BASELINE - used.cap, bottom = LetterinoFont.BASELINE;
        float scale = Math.min(h / (bottom - top), w / ink);
        float sx = x + (w - ink * scale) / 2F;
        float sy = y + (h - (bottom - top) * scale) / 2F - top * scale;
        g.pose().pushPose();
        g.pose().translate(sx, sy, 0F);
        g.pose().scale(scale, scale, 1F);
        g.drawString(font, FormattedCharSequence.forward(text, mf.style()), 0, 0, colour, false);
        g.pose().popPose();
    }

    // --- layout tab -----------------------------------------------------------------------------

    private static final int FIT_LABEL = 6, FIT_Y = 17, FIT_W = 96, FIT_PITCH = 98;
    private static final int SIZE_W = 28, SIZE_PITCH = 30, SIZE_X = CARD_W - PAD - 2 * SIZE_PITCH - SIZE_W;
    private static final int OVER_LABEL = 42, OVER_Y = 53, OVER_W = 72, OVER_PITCH = 74;
    private static final int ALIGN_W = 28, ALIGN_PITCH = 30, ALIGN_X = SIZE_X;
    private static final int PANEL_LABEL = 78, PANEL_Y = 89, LOCK_W = 130, STEP_X = PAD + LOCK_W + 10, STEP_KEY = 16, STEP_SHOW = 64;
    private static final int SPAN_Y = 114, POWER_Y = 126;
    private static final String[] ALIGN_NAMES = {"left", "center", "right"};
    private static final String[] FIT_TIPS = {"letterino.tip.fit.block", "letterino.tip.fit.auto"};

    private void drawLayoutTab(GuiGraphics g, int mx, int my) {
        // fit
        label(g, "letterino.screen.fit", PAD, FIT_LABEL);
        int hover = segments(g, PAD, FIT_Y, FIT_W, FIT_PITCH, names("letterino.fit.", "block", "auto"), s.fit.ordinal(), mx, my);
        if (hover >= 0) {
            tooltip.add(Lang.component(FIT_TIPS[hover]));
        }
        // size (block) / height (auto)
        int max = maxSize();
        label(g, s.fit == LetterinoSettings.Fit.AUTO ? "letterino.screen.height" : "letterino.screen.size", SIZE_X, FIT_LABEL);
        String[] sizes = {"1", "2", "3"};
        hover = segments(g, SIZE_X, FIT_Y, SIZE_W, SIZE_PITCH, sizes, s.size - 1, mx, my);
        for (int i = max; i < 3; i++) {
            int sx = l + CARD_X + SIZE_X + i * SIZE_PITCH, sy = t + CARD_Y + FIT_Y;
            g.fill(sx + 1, sy + 1, sx + SIZE_W - 1, sy + KEY_H - 1, 0x88202024);
        }
        if (hover >= 0) {
            tooltip.add(Lang.component(s.fit == LetterinoSettings.Fit.AUTO ? "letterino.tip.height" : "letterino.tip.size"));
            tooltip.add(Lang.component("letterino.screen.size_max", max));
        }
        // overflow
        label(g, "letterino.screen.overflow", PAD, OVER_LABEL);
        if (segments(g, PAD, OVER_Y, OVER_W, OVER_PITCH, names("letterino.overflow.", "shrink", "scroll"), s.overflow.ordinal(), mx, my) >= 0) {
            tooltip.add(Lang.component("letterino.tip.overflow"));
        }
        // alignment: three keys drawn as little text blocks
        label(g, "letterino.screen.align", ALIGN_X, OVER_LABEL);
        int ax = l + CARD_X + ALIGN_X, y = t + CARD_Y + OVER_Y;
        for (int i = 0; i < 3; i++) {
            int sx = ax + i * ALIGN_PITCH;
            boolean on = s.align.ordinal() == i;
            boolean over = CreateStyle.in(mx, my, sx, y, ALIGN_W, KEY_H);
            CreateStyle.pill(g, font, sx, y, ALIGN_W, KEY_H, "", on, over, 0);
            int ink = on ? 0xFFFFFFFF : CreateStyle.CAPTION;
            for (int r = 0; r < 3; r++) {
                int w = r == 1 ? 6 : 12;
                int bx = i == 0 ? sx + 8 : i == 1 ? sx + 15 - w / 2 : sx + 22 - w;
                g.fill(bx, y + 4 + r * 3, bx + w, y + 5 + r * 3, ink);
            }
            if (over) {
                tooltip.add(Lang.component("letterino.align." + ALIGN_NAMES[i]));
            }
        }
        // panel length: free / locked, and the locked length
        label(g, "letterino.screen.panel", PAD, PANEL_LABEL);
        int px = l + CARD_X + PAD, py = t + CARD_Y + PANEL_Y;
        boolean lockHover = CreateStyle.in(mx, my, px, py, LOCK_W, KEY_H);
        int half = LOCK_W / 2;
        CreateStyle.pill(g, font, px, py, half - 1, KEY_H, Lang.component("letterino.panel.free").getString(), !s.locked, lockHover, 0);
        CreateStyle.pill(g, font, px + half + 1, py, half - 1, KEY_H, Lang.component("letterino.panel.locked").getString(), s.locked, lockHover, 0);
        if (lockHover) {
            tooltip.add(Lang.component(s.locked ? "letterino.tip.locked" : "letterino.tip.free"));
        }
        int rest = rest();
        int shown = s.locked ? Math.min(lockLength, rest) : panel();
        int kx = l + CARD_X + STEP_X;
        boolean minusHover = s.locked && CreateStyle.in(mx, my, kx, py, STEP_KEY, KEY_H);
        boolean plusHover = s.locked && CreateStyle.in(mx, my, kx + STEP_KEY + STEP_SHOW + 4, py, STEP_KEY, KEY_H);
        CreateStyle.pill(g, font, kx, py, STEP_KEY, KEY_H, "-", s.locked, minusHover, 0);
        CreateStyle.sunken(g, kx + STEP_KEY + 2, py, kx + STEP_KEY + 2 + STEP_SHOW, py + KEY_H);
        CreateStyle.fitCentered(g, font, Lang.component("letterino.screen.blocks", shown, rest).getString(),
                kx + STEP_KEY + 2 + STEP_SHOW / 2.0, py + 4, STEP_SHOW - 4, s.locked ? CreateStyle.BRIGHT : CreateStyle.DIM, false);
        CreateStyle.pill(g, font, kx + STEP_KEY + STEP_SHOW + 4, py, STEP_KEY, KEY_H, "+", s.locked, plusHover, 0);
        if (CreateStyle.in(mx, my, kx, py, 2 * STEP_KEY + STEP_SHOW + 4, KEY_H)) {
            tooltip.add(Lang.component(s.locked ? "letterino.tip.length" : "letterino.tip.length_free"));
        }
        LetterinoBlockEntity be = be();
        int first = be != null ? be.panelStart() + 1 : 1;
        label(g, "letterino.screen.span", PAD, SPAN_Y);
        CreateStyle.fitLeft(g, font, Lang.component("letterino.screen.span_value", first, first + panel() - 1, row()).getString(),
                l + CARD_X + PAD + 2 + font.width(Lang.component("letterino.screen.span")), t + CARD_Y + SPAN_Y, CARD_W - 2 * PAD - 60, TEXT_DARK, false);
        label(g, "letterino.screen.power_shared", PAD, POWER_Y);
    }

    // --- sign tab -------------------------------------------------------------------------------

    private static final int BG_LABEL = 6, BG_Y = 17, BG_W = 62, BG_PITCH = 64, WOOL_Y = 42, BOTH_LABEL = 66, BOTH_Y = 77, BOTH_W = 120;

    private void drawSignTab(GuiGraphics g, int mx, int my) {
        label(g, "letterino.screen.background", PAD, BG_LABEL);
        if (segments(g, PAD, BG_Y, BG_W, BG_PITCH, names("letterino.bg.", "transparent", "planks", "wool", "iron"), s.background.ordinal(), mx, my) >= 0) {
            tooltip.add(Lang.component("letterino.tip.background"));
        }
        int x = l + CARD_X + PAD;
        if (s.background == LetterinoSettings.Background.WOOL) {
            int y = t + CARD_Y + WOOL_Y;
            for (int i = 0; i < 16; i++) {
                int cx = x + i * 16;
                boolean hover = CreateStyle.in(mx, my, cx, y, 13, 13);
                g.fill(cx - 1, y - 1, cx + 14, y + 14, i == s.wool ? 0xFFFFFFFF : hover ? 0xFFB0B0B8 : 0xFF1E1E20);
                g.fill(cx, y, cx + 13, y + 13, 0xFF000000 | DyeColor.byId(i).getTextureDiffuseColor());
                if (hover) {
                    tooltip.add(Component.translatable("color.minecraft." + DyeColor.byId(i).getName()));
                }
            }
        }
        label(g, "letterino.screen.sides", PAD, BOTH_LABEL);
        int by = t + CARD_Y + BOTH_Y;
        boolean bothHover = CreateStyle.in(mx, my, x, by, BOTH_W, KEY_H);
        CreateStyle.pill(g, font, x, by, BOTH_W, KEY_H, Lang.component("letterino.screen.both").getString(), s.both, bothHover, 16);
        CreateStyle.lamp(g, x + 8, by + 5, 6, CreateStyle.LAMP_GREEN, s.both);
        if (bothHover) {
            tooltip.add(Lang.component("letterino.tip.both"));
        }
        // base plate: hidden or shown (only the look: the pins and the pick box stay)
        label(g, "letterino.screen.plate", PLATE_X, BOTH_LABEL);
        int px = l + CARD_X + PLATE_X;
        boolean plateHover = CreateStyle.in(mx, my, px, by, BOTH_W, KEY_H);
        CreateStyle.pill(g, font, px, by, BOTH_W, KEY_H, Lang.component("letterino.screen.hide_plate").getString(), s.hidePlate, plateHover, 16);
        CreateStyle.lamp(g, px + 8, by + 5, 6, CreateStyle.LAMP_GREEN, s.hidePlate);
        if (plateHover) {
            tooltip.add(Lang.component("letterino.tip.hide_plate"));
        }
        // text direction: only a column (bottom-up / top-down) and a hanging sign (upright / upside down) have one
        Letterino.Mount mount = mount();
        if (mount.column() || mount.hanging()) {
            label(g, "letterino.screen.direction", PAD, DIR_LABEL);
            String[] labels = mount.column() ? COLUMN_DIRS : HANGING_DIRS;
            int selected = mount.secondDirection() ? 1 : 0;
            String[] shown = {Lang.component(labels[0]).getString(), Lang.component(labels[1]).getString()};
            if (segments(g, PAD, DIR_Y, DIR_W, DIR_PITCH, shown, selected, mx, my) >= 0) {
                tooltip.add(Lang.component(mount.column() ? "letterino.tip.direction.column" : "letterino.tip.direction.hanging"));
            }
        }
    }

    private static final int PLATE_X = 139;
    private static final int DIR_LABEL = 102, DIR_Y = 113, DIR_W = 96, DIR_PITCH = 98;
    private static final String[] COLUMN_DIRS = {"letterino.direction.bottom_up", "letterino.direction.top_down"};
    private static final String[] HANGING_DIRS = {"letterino.direction.upright", "letterino.direction.upside_down"};

    private Letterino.Mount mount() {
        LetterinoBlockEntity be = be();
        return be != null && be.getBlockState().getBlock() instanceof Letterino.Sign
                ? be.getBlockState().getValue(Letterino.MOUNT) : Letterino.Mount.ROW;
    }

    /** Ticks left to keep taking the panel's locked flag from the server after the reading order was turned round. */
    private int resync;

    // --- input ----------------------------------------------------------------------------------

    private void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (CreateStyle.overDone(mx, my, l, t, EXTRA_W, EXTRA)) {
            click();
            onClose();
            return true;
        }
        int tabHit = CreateStyle.tabAt(l + 20, t + TAB_Y, TAB_W, TAB_H, TABS, mx, my);
        if (tabHit >= 0) {
            if (tabHit != tab) {
                tab = rememberedTab = tabHit;
                applyTab();
                click();
            }
            return true;
        }
        if (button == 0 && tab == TAB_TEXT && CreateStyle.in(mx, my, sliderX() - 8, t + CARD_Y + SPEED_Y, 3 * SLIDER_STEP + 16, 16)) {
            draggingSpeed = true;
            setSpeedFrom(mx);
            return true;
        }
        if (button == 0) {
            boolean changed = switch (tab) {
                case TAB_FONT -> clickFontTab(mx, my);
                case TAB_LAYOUT -> clickLayoutTab(mx, my);
                case TAB_SIGN -> clickSignTab(mx, my);
                default -> clickTextTab(mx, my);
            };
            if (changed) {
                click();
                send();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void setSpeedFrom(double mx) {
        int v = Math.max(1, Math.min(4, (int) Math.round((mx - sliderX()) / SLIDER_STEP) + 1));
        if (v != s.speed) {
            s.speed = v;
            send();
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingSpeed) {
            setSpeedFrom(mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (draggingSpeed) {
            draggingSpeed = false;
            click();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (tab == TAB_TEXT && CreateStyle.in(mx, my, sliderX() - 8, t + CARD_Y + SPEED_Y, 3 * SLIDER_STEP + 16, 26)) {
            int v = Math.max(1, Math.min(4, s.speed + (scrollY > 0 ? 1 : -1)));
            if (v != s.speed) {
                s.speed = v;
                send();
            }
            return true;
        }
        if (tab == TAB_LAYOUT && s.locked && in(mx, my, STEP_X, PANEL_Y, 2 * STEP_KEY + STEP_SHOW + 4, KEY_H)) {
            if (stepLength(scrollY > 0 ? 1 : -1)) {
                click();
                send();
            }
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    private boolean stepLength(int by) {
        int next = Math.max(1, Math.min(rest(), Math.min(lockLength, rest()) + by));
        if (next == lockLength) {
            return false;
        }
        lockLength = next;
        return true;
    }

    private boolean clickTextTab(double mx, double my) {
        for (int i = 0; i < 16; i++) {
            if (in(mx, my, PAD + i * CHIP_PITCH, COL_Y, CHIP_W, CHIP_H)) {
                s.colour = i;
                return true;
            }
        }
        int hit = segmentAt(mx, my, PAD, MODE_Y, MODE_W, MODE_PITCH, 3);
        if (hit >= 0) {
            s.mode = LetterinoSettings.Mode.values()[hit];
            return true;
        }
        hit = segmentAt(mx, my, SW_X, MODE_Y, SW_CELL - 1, SW_CELL, 4);
        if (hit >= 0) {
            s.sw = LetterinoSettings.Switch.values()[hit];
            return true;
        }
        return false;
    }

    private boolean clickFontTab(double mx, double my) {
        LetterinoFont[] fonts = LetterinoFont.values();
        for (int i = 0; i < fonts.length; i++) {
            if (in(mx, my, PAD + (i % 4) * TILE_PITCH_X, TILE_Y + (i / 4) * TILE_PITCH_Y, TILE_W, TILE_H)) {
                s.font = fonts[i];
                return true;
            }
        }
        if (in(mx, my, PAD, STYLE_Y, STYLE_W, KEY_H)) {
            s.bold = !s.bold;
            return true;
        }
        if (in(mx, my, PAD + TILE_PITCH_X, STYLE_Y, STYLE_W, KEY_H)) {
            s.italic = !s.italic;
            return true;
        }
        if (in(mx, my, PAD, BLUR_Y, CARD_W - 2 * PAD, KEY_H)) {
            s.neonBlur = !s.neonBlur;
            return true;
        }
        return false;
    }

    private boolean clickLayoutTab(double mx, double my) {
        int hit = segmentAt(mx, my, PAD, FIT_Y, FIT_W, FIT_PITCH, 2);
        if (hit >= 0) {
            s.fit = LetterinoSettings.Fit.values()[hit];
            return true;
        }
        hit = segmentAt(mx, my, SIZE_X, FIT_Y, SIZE_W, SIZE_PITCH, 3);
        if (hit >= 0) {
            if (hit + 1 > maxSize()) {
                return false;
            }
            s.size = hit + 1;
            return true;
        }
        hit = segmentAt(mx, my, PAD, OVER_Y, OVER_W, OVER_PITCH, 2);
        if (hit >= 0) {
            s.overflow = LetterinoSettings.Overflow.values()[hit];
            return true;
        }
        hit = segmentAt(mx, my, ALIGN_X, OVER_Y, ALIGN_W, ALIGN_PITCH, 3);
        if (hit >= 0) {
            s.align = LetterinoSettings.Align.values()[hit];
            return true;
        }
        if (in(mx, my, PAD, PANEL_Y, LOCK_W, KEY_H)) {
            double half = l + CARD_X + PAD + LOCK_W / 2.0;
            boolean lock = mx >= half;
            if (lock == s.locked) {
                return false;
            }
            s.locked = lock;
            lockLength = panel();
            return true;
        }
        if (s.locked && in(mx, my, STEP_X, PANEL_Y, STEP_KEY, KEY_H)) {
            return stepLength(-1);
        }
        if (s.locked && in(mx, my, STEP_X + STEP_KEY + STEP_SHOW + 4, PANEL_Y, STEP_KEY, KEY_H)) {
            return stepLength(1);
        }
        return false;
    }

    private boolean clickSignTab(double mx, double my) {
        int hit = segmentAt(mx, my, PAD, BG_Y, BG_W, BG_PITCH, 4);
        if (hit >= 0) {
            s.background = LetterinoSettings.Background.values()[hit];
            return true;
        }
        if (s.background == LetterinoSettings.Background.WOOL) {
            for (int i = 0; i < 16; i++) {
                if (in(mx, my, PAD + i * 16, WOOL_Y, 13, 13)) {
                    s.wool = i;
                    return true;
                }
            }
        }
        if (in(mx, my, PAD, BOTH_Y, BOTH_W, KEY_H)) {
            s.both = !s.both;
            return true;
        }
        if (in(mx, my, PLATE_X, BOTH_Y, BOTH_W, KEY_H)) {
            s.hidePlate = !s.hidePlate;
            return true;
        }
        Letterino.Mount mount = mount();
        if (mount.column() || mount.hanging()) {
            int hit2 = segmentAt(mx, my, PAD, DIR_Y, DIR_W, DIR_PITCH, 2);
            boolean second = mount.secondDirection();
            if (hit2 >= 0 && (hit2 == 1) != second) {
                // a mount change goes alone: the server turns the chain round and may lock panels, which
                // this screen then takes back (resync) so its next edit does not undo them
                click();
                PacketDistributor.sendToServer(new LetterinoEditPacket(pos, s.copy().clamp(), Math.max(1, lockLength), mount.reversed().ordinal()));
                resync = 20;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tab == TAB_TEXT && textBox.isFocused() && key != GLFW.GLFW_KEY_ESCAPE) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                textBox.setFocused(false);
                return true;
            }
            return textBox.keyPressed(key, scan, modifiers) || true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
