package com.cio.createinteroperable.letterino;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LetterinoLayoutTest {
    private static LetterinoSettings with(String text, int size, LetterinoSettings.Overflow overflow) {
        LetterinoSettings s = new LetterinoSettings();
        s.text = text;
        s.size = size;
        s.overflow = overflow;
        s.align = LetterinoSettings.Align.LEFT;
        return s;
    }

    @Test
    void sizeIsLimitedByChainAndRoom() {
        assertEquals(1, LetterinoLayout.maxScale(1, 3));
        assertEquals(2, LetterinoLayout.maxScale(5, 2));
        assertEquals(3, LetterinoLayout.maxScale(32, 9));
        LetterinoLayout l = LetterinoLayout.compute(2, 3, with("A", 3, LetterinoSettings.Overflow.SHRINK));
        assertEquals(2, l.scale());
    }

    @Test
    void textIsCentredInTheChain() {
        LetterinoSettings s = with("HI", 2, LetterinoSettings.Overflow.SHRINK);
        assertEquals(LetterinoSettings.Align.LEFT, s.align);
        assertEquals(0, LetterinoLayout.compute(8, 3, s).offset());
        s.align = LetterinoSettings.Align.RIGHT;
        assertEquals(4, LetterinoLayout.compute(8, 3, s).offset());
        s.align = LetterinoSettings.Align.CENTER;
        LetterinoLayout l = LetterinoLayout.compute(8, 3, s);
        assertEquals(2, l.scale());
        assertEquals(2, l.offset());
        assertEquals(2, l.column(1) - l.column(0));
    }

    @Test
    void shrinkLowersTheLettersUntilTheyFit() {
        LetterinoLayout l = LetterinoLayout.compute(6, 3, with("ABCDEF", 3, LetterinoSettings.Overflow.SHRINK));
        assertEquals(1, l.scale());
        assertEquals(6, l.cap());
        assertFalse(l.scrolling());
    }

    @Test
    void scrollKeepsTheSizeAndWalksTheText() {
        LetterinoLayout l = LetterinoLayout.compute(4, 3, with("ABCDEFGH", 2, LetterinoSettings.Overflow.SCROLL));
        assertEquals(2, l.scale());
        assertTrue(l.scrolling());
        assertEquals(2, l.cap());
        assertEquals('A', l.charAt("ABCDEFGH", 0, 0));
        assertEquals('C', l.charAt("ABCDEFGH", 0, 2));
        assertEquals(' ', l.charAt("ABCDEFGH", 0, 8));
    }

    @Test
    void glowStatesAreOrdered() {
        for (int slot = 0; slot < 4; slot++) {
            for (double t = 0; t < 400; t += 7) {
                assertEquals(0F, LetterinoGlow.brightness(LetterinoGlow.Power.OFF, LetterinoSettings.Mode.STEADY, slot, t, t));
                float brown = LetterinoGlow.brightness(LetterinoGlow.Power.BROWN, LetterinoSettings.Mode.STEADY, slot, t, t);
                assertTrue(brown > 0F && brown < 0.65F, "brown " + brown);
                assertEquals(1F, LetterinoGlow.brightness(LetterinoGlow.Power.ON, LetterinoSettings.Mode.STEADY, slot, t, t));
                float wave = LetterinoGlow.brightness(LetterinoGlow.Power.ON, LetterinoSettings.Mode.WAVE, slot, t, t);
                assertTrue(wave >= LetterinoGlow.TUBE - 1e-4 && wave <= 1F + 1e-4);
            }
        }
    }
}
