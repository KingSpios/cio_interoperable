package com.cio.createinteroperable.letterino;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LetterinoPanelsTest {
    private static boolean[] cuts(int total, int... at) {
        boolean[] c = new boolean[total];
        for (int i : at) {
            c[i] = true;
        }
        return c;
    }

    @Test
    void aRowWithoutMarksIsOnePanel() {
        assertEquals(List.of(new LetterinoPanels.Panel(0, 10)), LetterinoPanels.split(new boolean[10]));
    }

    @Test
    void theFirstBlockAlwaysStartsAPanelWhateverItsMark() {
        assertEquals(List.of(new LetterinoPanels.Panel(0, 3), new LetterinoPanels.Panel(3, 2)),
                LetterinoPanels.split(cuts(5, 0, 3)));
    }

    @Test
    void lockingShortMarksTheBlockAfterTheEnd() {
        boolean[] after = LetterinoPanels.lock(new boolean[10], 2, 4);
        assertArrayEquals(cuts(10, 4), after);
        assertEquals(List.of(new LetterinoPanels.Panel(0, 4), new LetterinoPanels.Panel(4, 6)), LetterinoPanels.split(after));
    }

    @Test
    void lockingLongerTakesBlocksFromTheNextPanelAndKeepsLaterBoundaries() {
        boolean[] after = LetterinoPanels.lock(cuts(10, 4, 7), 0, 6);
        assertArrayEquals(cuts(10, 6, 7), after);
        assertEquals(List.of(new LetterinoPanels.Panel(0, 6), new LetterinoPanels.Panel(6, 1), new LetterinoPanels.Panel(7, 3)),
                LetterinoPanels.split(after));
    }

    @Test
    void lockingAMiddlePanelShorterLeavesTheRestAsItsOwnPanel() {
        boolean[] after = LetterinoPanels.lock(cuts(10, 4, 8), 5, 2);
        assertEquals(List.of(new LetterinoPanels.Panel(0, 4), new LetterinoPanels.Panel(4, 2), new LetterinoPanels.Panel(6, 2),
                new LetterinoPanels.Panel(8, 2)), LetterinoPanels.split(after));
    }

    @Test
    void lockingToTheRowsEndAddsNoMarkAndLengthsAreClamped() {
        assertArrayEquals(new boolean[6], LetterinoPanels.lock(new boolean[6], 0, 6));
        assertArrayEquals(new boolean[6], LetterinoPanels.lock(new boolean[6], 0, 99));
        assertArrayEquals(cuts(6, 3, 4), LetterinoPanels.lock(cuts(6, 3), 3, 0));
    }

    @Test
    void freeingRunsThePanelToTheRowsEnd() {
        boolean[] after = LetterinoPanels.unlock(cuts(10, 4, 7), 5);
        assertArrayEquals(cuts(10, 4), after);
        assertEquals(new LetterinoPanels.Panel(4, 6), LetterinoPanels.containing(after, 9));
    }

    @Test
    void reversingKeepsTheSamePanelsOnTheSameBlocks() {
        // panels [0,2) [2,4) [4,5) read the other way: blocks 4 | 3 2 | 1 0 by old index
        boolean[] after = LetterinoPanels.reverse(cuts(5, 2, 4));
        assertArrayEquals(cuts(5, 1, 3), after);
        // in the new order (old index 4 - i) the marks sit at 1 and 3: panels of 1, 2, 2 blocks
        boolean[] newOrder = new boolean[5];
        for (int i = 0; i < 5; i++) {
            newOrder[4 - i] = after[i];
        }
        assertEquals(List.of(new LetterinoPanels.Panel(0, 1), new LetterinoPanels.Panel(1, 2), new LetterinoPanels.Panel(3, 2)),
                LetterinoPanels.split(newOrder));
    }

    @Test
    void reversingASinglePanelLeavesNoMarks() {
        assertArrayEquals(new boolean[6], LetterinoPanels.reverse(new boolean[6]));
    }
}
