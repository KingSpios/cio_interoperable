package com.cio.createinteroperable.letterino;

/**
 * Where a chain's letters go: pure arithmetic, no game types (unit tested).
 *
 * <p>A letter is {@code scale} blocks wide and tall, so a chain of {@code chain} blocks holds
 * {@code chain / scale} of them in one row. {@code scale} is what the player asked for, limited by
 * the chain's length and the room above it; when the text is longer than the row, SHRINK lowers it
 * (down to 1) and SCROLL keeps it and walks the text through the row one letter at a time.</p>
 *
 * @param scale     letter size in blocks (1-3)
 * @param cap       letters the row holds
 * @param letters   letters of text
 * @param scrolling the text moves through the row
 * @param offset    blank columns before the first letter, so the text sits in the middle of the sign
 * @param period    scroll steps for one full pass (text plus a row of blanks); 1 when not scrolling
 */
public record LetterinoLayout(int scale, int cap, int letters, boolean scrolling, int offset, int period) {

    /** The biggest letter this chain can show: its length, the room above, never more than 3. */
    public static int maxScale(int chain, int headroom) {
        return Math.max(1, Math.min(LetterinoSettings.MAX_SIZE, Math.min(chain, headroom)));
    }

    public static LetterinoLayout compute(int chain, int headroom, LetterinoSettings s) {
        int n = s.text.length();
        int scale = Math.min(Math.max(1, s.size), maxScale(chain, headroom));
        boolean scrolling = false;
        if (n > chain / scale) {
            if (s.overflow == LetterinoSettings.Overflow.SHRINK) {
                while (scale > 1 && n > chain / scale) {
                    scale--;
                }
            } else {
                scrolling = true;
            }
        }
        int cap = Math.max(1, chain / scale);
        int used = scrolling ? cap : Math.min(n, cap);
        int spare = Math.max(0, chain - used * scale);
        int offset = switch (s.align) {
            case LEFT -> 0;
            case RIGHT -> spare;
            default -> spare / 2;
        };
        return new LetterinoLayout(scale, cap, n, scrolling, offset, scrolling ? n + cap : 1);
    }

    /** The character in row slot {@code slot} (0-based) at scroll step {@code step}; a space for a blank. */
    public char charAt(String text, int slot, int step) {
        if (slot < 0 || slot >= cap) {
            return ' ';
        }
        int i = scrolling ? Math.floorMod(step + slot, period) : slot;
        return i < text.length() ? text.charAt(i) : ' ';
    }

    /** The first chain column of row slot {@code slot}. */
    public int column(int slot) {
        return offset + slot * scale;
    }
}
