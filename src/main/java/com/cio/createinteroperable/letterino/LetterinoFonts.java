package com.cio.createinteroperable.letterino;

import com.cio.createinteroperable.CreateInteroperable;
import it.unimi.dsi.fastutil.chars.Char2FloatOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * Client only: turns the font a sign asks for into one this client can really draw, and measures it.
 *
 * <p>The server only says which {@link LetterinoFont} a panel uses. A bundled font counts as drawable
 * when the client's font manager has it loaded, which is checked by measuring "H" in it: a loaded font
 * gives the advance {@code prepare_fonts.py} measured ({@link LetterinoFont#probe}), while a font that
 * is missing (a resource pack took it away) or whose TrueType file failed to load (its JSON then only
 * keeps the {@code minecraft:default} reference) gives the Minecraft font's 6 or the missing glyph's.
 * Anything not drawable falls back to {@link LetterinoFont#MINECRAFT}, so a sign never shows boxes.
 * The answer is kept for {@link #RECHECK_NS} so a resource reload is noticed.</p>
 *
 * <p>Only call from the render thread.</p>
 */
public final class LetterinoFonts {
    private LetterinoFonts() {
    }

    private static final long RECHECK_NS = 2_000_000_000L;
    private static final LetterinoFont[] FONTS = LetterinoFont.values();
    private static final boolean[] drawable = new boolean[FONTS.length];
    private static final MeasuredFont[] measured = new MeasuredFont[FONTS.length * 4];
    private static long checkedAt;
    private static boolean checked;

    /** The font's id for {@link Style#withFont}: vanilla's default for the Minecraft font. */
    public static ResourceLocation location(LetterinoFont font) {
        return font.bundled() ? CreateInteroperable.rl("letterino/" + font.id) : Style.DEFAULT_FONT;
    }

    /** Whether this client can draw {@code font} right now. */
    public static boolean drawable(LetterinoFont font) {
        refresh();
        return drawable[font.ordinal()];
    }

    /** {@code wanted} if this client can draw it, else the Minecraft font. */
    public static LetterinoFont effective(LetterinoFont wanted) {
        return drawable(wanted) ? wanted : LetterinoFont.MINECRAFT;
    }

    public static Style style(LetterinoFont font, boolean bold, boolean italic) {
        return Style.EMPTY.withFont(location(font)).withBold(bold).withItalic(italic);
    }

    /** One character, ready for {@link Font#drawInBatch}. */
    public static FormattedCharSequence glyph(char ch, Style style) {
        return FormattedCharSequence.forward(String.valueOf(ch), style);
    }

    /** Measurements of {@code wanted} as this client will draw it (already fallen back if need be). */
    public static MeasuredFont measure(LetterinoFont wanted, boolean bold, boolean italic) {
        refresh();
        LetterinoFont font = drawable[wanted.ordinal()] ? wanted : LetterinoFont.MINECRAFT;
        int key = font.ordinal() * 4 + (bold ? 2 : 0) + (italic ? 1 : 0);
        MeasuredFont m = measured[key];
        if (m == null) {
            m = new MeasuredFont(font, bold, italic);
            measured[key] = m;
        }
        return m;
    }

    private static void refresh() {
        long now = System.nanoTime();
        if (checked && now - checkedAt < RECHECK_NS) {
            return;
        }
        checked = true;
        checkedAt = now;
        Font font = Minecraft.getInstance().font;
        for (LetterinoFont f : FONTS) {
            boolean ok = true;
            if (f.bundled()) {
                float h = font.getSplitter().stringWidth(FormattedText.of("H", Style.EMPTY.withFont(location(f))));
                ok = Math.abs(h - f.probe) <= 1.0F && Math.abs(h - LetterinoFont.MINECRAFT.probe) > 0.5F;
            }
            drawable[f.ordinal()] = ok;
        }
        // advances may have changed with a reload: measure again on demand
        java.util.Arrays.fill(measured, null);
    }

    /** A font in one style as this client draws it: advances (cached) and the style to draw with. */
    public static final class MeasuredFont implements LetterinoFlow.Metrics {
        private final LetterinoFont font;
        private final boolean italic;
        private final Style style;
        private final Char2FloatOpenHashMap advances = new Char2FloatOpenHashMap();

        MeasuredFont(LetterinoFont font, boolean bold, boolean italic) {
            this.font = font;
            this.italic = italic;
            this.style = LetterinoFonts.style(font, bold, italic);
            advances.defaultReturnValue(Float.NaN);
        }

        @Override
        public float advance(char c) {
            float a = advances.get(c);
            if (Float.isNaN(a)) {
                a = Minecraft.getInstance().font.getSplitter().stringWidth(FormattedText.of(String.valueOf(c), style));
                advances.put(c, a);
            }
            return a;
        }

        @Override
        public LetterinoFont font() {
            return font;
        }

        @Override
        public boolean italic() {
            return italic;
        }

        public Style style() {
            return style;
        }
    }
}
