package com.cio.createinteroperable.trafficsignal.cee;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * What a train signal lens can show: a plain colour (the lens itself lights in it) or a lit symbol on
 * a dark lens ({@link #glyph}: Topsley's O, X, arrows and numbers, drawn as Land of Signals drew them,
 * a glowing sign over the lens). {@link #argb} is what the screen draws, {@link #tint} the colour of
 * the additive halo and god rays. Lang key {@code train_signal.colour.<key>}.
 */
public enum LensColour {
    GREEN(0xFF46DA62, 40, 255, 96, null),
    BLUE(0xFF3A8CFF, 40, 120, 255, null),
    ORANGE(0xFFFF8A2A, 255, 130, 24, null),
    YELLOW(0xFFF7C430, 255, 176, 24, null),
    RED(0xFFF0402E, 255, 46, 24, null),
    WHITE(0xFFF2F2F2, 255, 248, 232, null),
    O_GREEN(0xFF46DA62, 40, 255, 96, "o_green"),
    X_RED(0xFFF0402E, 255, 46, 24, "x_red"),
    FORWARD(0xFFF2F2F2, 255, 248, 232, "forward"),
    LEFT(0xFFF2F2F2, 255, 248, 232, "left"),
    RIGHT(0xFFF2F2F2, 255, 248, 232, "right"),
    DIGIT_1(0xFFF2F2F2, 255, 248, 232, "digit_1"),
    DIGIT_2(0xFFF2F2F2, 255, 248, 232, "digit_2"),
    DIGIT_3(0xFFF2F2F2, 255, 248, 232, "digit_3"),
    DIGIT_4(0xFFF2F2F2, 255, 248, 232, "digit_4"),
    DIGIT_5(0xFFF2F2F2, 255, 248, 232, "digit_5"),
    DIGIT_6(0xFFF2F2F2, 255, 248, 232, "digit_6");

    public final int argb;
    public final int[] tint;
    /** The symbol's texture name ({@code textures/block/topsley/glyph_<glyph>.png}, already coloured), or null for a plain colour. */
    @Nullable
    public final String glyph;

    LensColour(int argb, int r, int g, int b, @Nullable String glyph) {
        this.argb = argb;
        this.tint = new int[]{r, g, b};
        this.glyph = glyph;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
