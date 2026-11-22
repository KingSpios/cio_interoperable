package com.cio.createinteroperable.letterino;

import java.util.ArrayList;
import java.util.List;

/**
 * How a row of Letterinos (one power chain, up to 32 blocks) is cut into <b>panels</b>, each with its
 * own text, font and colours. Pure arithmetic on a row of "a panel starts here" marks (unit tested).
 *
 * <p>Every block carries a mark; the row's first block always starts a panel, whatever its mark says.
 * A panel runs from its start to the next start or the row's end. Locking a panel to N blocks marks
 * the block N after its start and clears the marks in between, so the boundary belongs to a physical
 * block: building elsewhere never moves it. A free panel runs to the row's end. Power is never split:
 * the whole row shares one supply.</p>
 */
public final class LetterinoPanels {
    private LetterinoPanels() {
    }

    /** {@code length} blocks from row index {@code start}. */
    public record Panel(int start, int length) {
        public int end() {
            return start + length;
        }

        public boolean contains(int index) {
            return index >= start && index < end();
        }
    }

    /** The panels of a row whose start marks are {@code cuts} (index 0 always starts one). */
    public static List<Panel> split(boolean[] cuts) {
        List<Panel> panels = new ArrayList<>();
        int total = cuts.length;
        int start = 0;
        for (int i = 1; i <= total; i++) {
            if (i == total || cuts[i]) {
                panels.add(new Panel(start, i - start));
                start = i;
            }
        }
        return panels;
    }

    /** The panel holding row index {@code index}. */
    public static Panel containing(boolean[] cuts, int index) {
        for (Panel p : split(cuts)) {
            if (p.contains(index)) {
                return p;
            }
        }
        return new Panel(0, Math.max(1, cuts.length));
    }

    /**
     * The marks after locking the panel holding {@code index} to {@code length} blocks (clamped to
     * 1 .. the rest of the row): its inner marks cleared, a mark where it now ends. A shorter panel
     * leaves its last blocks as a panel of their own; a longer one takes blocks from the next.
     */
    public static boolean[] lock(boolean[] cuts, int index, int length) {
        boolean[] next = cuts.clone();
        Panel p = containing(cuts, index);
        int n = Math.max(1, Math.min(length, cuts.length - p.start()));
        int end = p.start() + n;
        for (int i = p.start() + 1; i < end; i++) {
            next[i] = false;
        }
        if (end < cuts.length) {
            next[end] = true;
        }
        return next;
    }

    /**
     * The marks after the row's reading order is turned round (a column switched between bottom-up and
     * top-down, a hanging sign between upright and upside down), still indexed by the <em>old</em>
     * order so they stay on the same blocks: each panel now starts at the block that used to be its
     * last, so the same blocks keep forming the same panels. Old index {@code n - 1} becomes the
     * row's first block, whose mark is never read: it is left clear.
     */
    public static boolean[] reverse(boolean[] cuts) {
        boolean[] next = new boolean[cuts.length];
        for (Panel p : split(cuts)) {
            if (p.end() < cuts.length) {
                next[p.end() - 1] = true;
            }
        }
        return next;
    }

    /**
     * The marks after freeing the panel holding {@code index}: every mark after its start goes, so it
     * runs to the row's end (taking in the panels after it) and grows when blocks are added there.
     * Only the row's last panel can be free; every panel before it is locked.
     */
    public static boolean[] unlock(boolean[] cuts, int index) {
        boolean[] next = cuts.clone();
        Panel p = containing(cuts, index);
        for (int i = p.start() + 1; i < next.length; i++) {
            next[i] = false;
        }
        return next;
    }
}
