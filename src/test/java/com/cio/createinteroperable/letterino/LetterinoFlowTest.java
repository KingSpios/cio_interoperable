package com.cio.createinteroperable.letterino;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LetterinoFlowTest {
    private static final float EPS = 1.0E-4F;

    /** The Minecraft font as the client measures it: 6 units a letter (5 of ink + the 1 unit gap), 4 a space. */
    private static LetterinoFlow.Metrics minecraft(boolean italic) {
        return new LetterinoFlow.Metrics() {
            @Override
            public float advance(char c) {
                return c == ' ' ? 4F : 6F;
            }

            @Override
            public LetterinoFont font() {
                return LetterinoFont.MINECRAFT;
            }

            @Override
            public boolean italic() {
                return italic;
            }
        };
    }

    private static LetterinoSettings auto(String text, int size) {
        LetterinoSettings s = new LetterinoSettings();
        s.text = text;
        s.size = size;
        s.fit = LetterinoSettings.Fit.AUTO;
        s.align = LetterinoSettings.Align.CENTER;
        return s;
    }

    @Test
    void blockPerfectKeepsTheOldMinecraftPlacement() {
        LetterinoSettings s = new LetterinoSettings();
        s.fit = LetterinoSettings.Fit.BLOCK;
        s.align = LetterinoSettings.Align.LEFT;
        s.text = "A";
        LetterinoFlow.Result r = LetterinoFlow.compute(s, 1, 1, minecraft(false), 0);
        assertEquals(1, r.glyphs().size());
        LetterinoFlow.Glyph g = r.glyphs().get(0);
        float f = (16F - 1F) / 8F / 16F;  // the old renderer: 8 font rows fill 15 pixel rows
        assertEquals(f, g.sy(), EPS);
        assertEquals(f, g.sx(), EPS);
        assertEquals(1F, g.y(), EPS);
        assertEquals((1F - 5 * f) / 2F, g.x(), EPS);
        assertEquals(0, g.column());
    }

    @Test
    void autoFitCentresTheInkBothWays() {
        LetterinoFlow.Result r = LetterinoFlow.compute(auto("HI", 1), 4, 1, minecraft(false), 0);
        List<LetterinoFlow.Glyph> gs = r.glyphs();
        assertEquals(2, gs.size());
        float f = gs.get(0).sy();
        float top = gs.get(0).y();
        float baseline = top - LetterinoFont.BASELINE * f;
        // capitals from 1 px above the bottom to 1 px below the top: no descender, so no room kept for one
        assertEquals(LetterinoFlow.PX, baseline, EPS);
        assertEquals(1F - LetterinoFlow.PX, top, EPS);
        float left = gs.get(0).x();
        float right = gs.get(1).x() + 5 * f;
        assertEquals(4F - right, left, EPS);
        assertEquals(1, gs.get(0).column());
        assertEquals(2, gs.get(1).column());
    }

    @Test
    void aDescenderMakesRoomBelowTheBaseline() {
        float plain = LetterinoFlow.compute(auto("HH", 1), 8, 1, minecraft(false), 0).glyphs().get(0).sy();
        float low = LetterinoFlow.compute(auto("Hg", 1), 8, 1, minecraft(false), 0).glyphs().get(0).sy();
        assertTrue(low < plain);
    }

    @Test
    void autoShrinkFitsLongTextInsideTheMargin() {
        LetterinoFlow.Result r = LetterinoFlow.compute(auto("HHHHHHHHHH", 3), 2, 3, minecraft(false), 0);
        assertFalse(r.scrolling());
        assertEquals(3, r.rows());
        List<LetterinoFlow.Glyph> gs = r.glyphs();
        LetterinoFlow.Glyph last = gs.get(gs.size() - 1);
        assertEquals(2F - LetterinoFlow.PX, last.x() + 5 * last.sx(), EPS);
        assertEquals(LetterinoFlow.PX, gs.get(0).x(), EPS);
    }

    @Test
    void autoRowsIgnoreThePanelLengthButNotTheRoomAbove() {
        assertEquals(3, LetterinoFlow.rows(auto("A", 3), 1, 3));
        assertEquals(2, LetterinoFlow.rows(auto("A", 3), 1, 2));
        assertEquals(3, LetterinoFlow.maxSize(auto("A", 1), 1, 3));
    }

    @Test
    void autoScrollKeepsTheHeightAndShowsWholeLettersOnly() {
        LetterinoSettings s = auto("HELLO WORLD", 1);
        s.overflow = LetterinoSettings.Overflow.SCROLL;
        for (int step = 0; step < 40; step++) {
            LetterinoFlow.Result r = LetterinoFlow.compute(s, 3, 1, minecraft(false), step);
            assertTrue(r.scrolling());
            for (LetterinoFlow.Glyph g : r.glyphs()) {
                assertTrue(g.x() >= LetterinoFlow.PX - EPS);
                assertTrue(g.x() + 5 * g.sx() <= 3F - LetterinoFlow.PX + EPS);
            }
        }
    }

    @Test
    void italicLeansAreKeptInsideTheSquare() {
        LetterinoSettings s = new LetterinoSettings();
        s.fit = LetterinoSettings.Fit.BLOCK;
        s.align = LetterinoSettings.Align.LEFT;
        s.text = "A";
        LetterinoFlow.Glyph g = LetterinoFlow.compute(s, 1, 1, minecraft(true), 0).glyphs().get(0);
        // the foot leans 1 unit left of the pen, the head 1 unit right of the ink: 7 units wide, centred
        float inkLeft = g.x() - g.sx();
        float inkRight = g.x() + 6 * g.sx();
        assertEquals(1F - inkRight, inkLeft, EPS);
    }
}
