package com.cio.createinteroperable.letterino;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every letter of a panel goes, in block units: pure maths (unit tested), shared by the world
 * renderer and the screen's preview so they always agree.
 *
 * <p>Coordinates: x from the panel's left edge (as seen from the front), y up from the bottom of the
 * row. A {@link Glyph} is drawn by translating to ({@code x}, {@code y}) and scaling font units by
 * ({@code sx}, -{@code sy}): font unit 0 (the top of the line) lands on {@code y}, the baseline
 * {@link LetterinoFont#BASELINE} units lower.</p>
 *
 * <ul>
 *   <li>{@link LetterinoSettings.Fit#BLOCK} ("block perfect"): every letter fills a square of
 *   {@code scale} x {@code scale} blocks ({@link LetterinoLayout}); capital top to descender bottom
 *   span the usable 16 * scale - 1 pixels; a letter wider than its square is narrowed, never shrunk.</li>
 *   <li>{@link LetterinoSettings.Fit#AUTO}: the panel is one surface {@code length} blocks wide and
 *   {@code rows} tall. The text is set as one line at the biggest size that fits inside a 1 px margin,
 *   centred vertically on its own ink (descender room only when the text has one) and aligned
 *   left / centre / right. Too long: SHRINK makes it smaller, SCROLL keeps the full height and walks
 *   the text through the panel a letter at a time.</li>
 * </ul>
 */
public final class LetterinoFlow {
    private LetterinoFlow() {
    }

    /** One pixel of a block. */
    public static final float PX = 1F / 16F;
    /** Letters (in any font) that reach below the baseline. */
    static final String DESCENDERS = "gjpqyQ,;_";
    /** Minecraft's italic shears each glyph by this many units of x per unit of y. */
    static final float ITALIC_SLOPE = 0.25F;

    /** What the layout needs to know about a font as the client will draw it. */
    public interface Metrics {
        /** The advance of {@code c} in font units, bold included. */
        float advance(char c);

        LetterinoFont font();

        boolean italic();
    }

    /**
     * @param slot   the letter's place in the visible row, left to right (drives the wave)
     * @param column the panel column (block) that draws it, 0 = leftmost
     */
    public record Glyph(int slot, char ch, int column, float x, float y, float sx, float sy) {
    }

    /**
     * @param rows      how tall the lettering is, in blocks (the backing is drawn this tall)
     * @param scrolling the text walks through the panel
     */
    public record Result(List<Glyph> glyphs, int rows, boolean scrolling) {
    }

    /** How many rows the lettering takes: AUTO uses the size as the sign's height; BLOCK the letter size actually used. */
    public static int rows(LetterinoSettings s, int length, int headroom) {
        if (s.fit == LetterinoSettings.Fit.AUTO) {
            return autoRows(s, headroom);
        }
        return LetterinoLayout.compute(length, headroom, s).scale();
    }

    /** The tallest an AUTO sign may be: the size asked for, limited only by the room above (a 1-block panel may stand 3 tall). */
    public static int autoRows(LetterinoSettings s, int headroom) {
        return Math.max(1, Math.min(Math.min(s.size, LetterinoSettings.MAX_SIZE), headroom));
    }

    /** The biggest size the size selector offers: AUTO only needs the room above, BLOCK also needs the panel to be that long. */
    public static int maxSize(LetterinoSettings s, int length, int headroom) {
        return s.fit == LetterinoSettings.Fit.AUTO ? Math.max(1, Math.min(LetterinoSettings.MAX_SIZE, headroom))
                : LetterinoLayout.maxScale(length, headroom);
    }

    /** The panel's letters at scroll step {@code step}. */
    public static Result compute(LetterinoSettings s, int length, int headroom, Metrics m, int step) {
        return s.fit == LetterinoSettings.Fit.AUTO ? auto(s, Math.max(1, length), headroom, m, step)
                : block(s, Math.max(1, length), headroom, m, step);
    }

    // --- block perfect ---------------------------------------------------------------------------

    private static Result block(LetterinoSettings s, int length, int headroom, Metrics m, int step) {
        LetterinoLayout layout = LetterinoLayout.compute(length, headroom, s);
        int scale = layout.scale();
        LetterinoFont font = m.font();
        float top = LetterinoFont.BASELINE - font.cap;
        float bottom = LetterinoFont.BASELINE + font.desc;
        float f = (scale - PX) / (bottom - top);
        float y = scale + top * f;
        float room = scale - 2 * PX;
        List<Glyph> out = new ArrayList<>();
        for (int slot = 0; slot < layout.cap(); slot++) {
            char ch = layout.charAt(s.text, slot, step);
            if (ch == ' ') {
                continue;
            }
            float left = inkLeft(m, bottom);
            float width = inkRight(m, m.advance(ch), top) - left;
            float sx = width * f > room ? room / Math.max(0.01F, width) : f;
            int column = layout.column(slot);
            float x = column + (scale - width * sx) / 2F - left * sx;
            out.add(new Glyph(slot, ch, column, x, y, sx, f));
        }
        return new Result(out, scale, layout.scrolling());
    }

    // --- auto fit ----------------------------------------------------------------------------------

    private static Result auto(LetterinoSettings s, int length, int headroom, Metrics m, int step) {
        int rows = autoRows(s, headroom);
        String text = s.text;
        List<Glyph> out = new ArrayList<>();
        if (text.isEmpty()) {
            return new Result(out, rows, false);
        }
        LetterinoFont font = m.font();
        boolean descends = false;
        for (int i = 0; i < text.length() && !descends; i++) {
            descends = DESCENDERS.indexOf(text.charAt(i)) >= 0;
        }
        float top = LetterinoFont.BASELINE - font.cap;
        float bottom = LetterinoFont.BASELINE + (descends ? font.desc : 0F);
        float roomW = length - 2 * PX;
        float roomH = rows - 2 * PX;
        float left = inkLeft(m, bottom);
        float advance = 0F;
        for (int i = 0; i < text.length(); i++) {
            advance += m.advance(text.charAt(i));
        }
        float width = inkRight(m, advance, top) - left;
        float fit = roomH / (bottom - top);
        boolean scrolling = false;
        float f = fit;
        if (width * fit > roomW) {
            if (s.overflow == LetterinoSettings.Overflow.SHRINK) {
                f = roomW / Math.max(0.01F, width);
            } else {
                scrolling = true;
            }
        }
        // the ink box (top .. bottom) centred in the rows
        float y = rows / 2F + (bottom - top) * f / 2F + top * f;
        if (!scrolling) {
            float x0 = switch (s.align) {
                case LEFT -> PX;
                case RIGHT -> length - PX - width * f;
                default -> (length - width * f) / 2F;
            };
            float pen = x0 - left * f;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                float a = m.advance(ch) * f;
                if (ch != ' ') {
                    out.add(new Glyph(i, ch, column(pen + a / 2F, length), pen, y, f, f));
                }
                pen += a;
            }
            return new Result(out, rows, false);
        }
        // marquee: the text, then a panel's width of blanks, round and round; the window shows whole letters only
        float blank = Math.max(1F, m.advance(' ')) * f;
        int blanks = (int) Math.ceil(roomW / blank);
        int period = text.length() + blanks;
        int start = Math.floorMod(step + text.length(), period);
        float right = length - PX;
        float pen = PX - left * f;
        for (int k = 0; k < period; k++) {
            int i = (start + k) % period;
            char ch = i < text.length() ? text.charAt(i) : ' ';
            float a = m.advance(ch) * f;
            if (pen + inkRight(m, m.advance(ch), top) * f > right + 1.0E-4F) {
                break;
            }
            if (ch != ' ') {
                out.add(new Glyph(k, ch, column(pen + a / 2F, length), pen, y, f, f));
            }
            pen += a;
        }
        return new Result(out, rows, true);
    }

    private static int column(float x, int length) {
        return Math.max(0, Math.min(length - 1, (int) Math.floor(x)));
    }

    // --- ink extents ---------------------------------------------------------------------------------

    /** Where the ink starts, relative to the pen: italic leans the bottom left. */
    static float inkLeft(Metrics m, float bottom) {
        return m.italic() ? Math.min(0F, 1F - ITALIC_SLOPE * bottom) : 0F;
    }

    /** Where the ink ends for an advance of {@code advance} units: the bitmap font's trailing gap off, italic's lean on. */
    static float inkRight(Metrics m, float advance, float top) {
        return advance - m.font().trailing + (m.italic() ? Math.max(0F, 1F - ITALIC_SLOPE * top) : 0F);
    }
}
