package com.cio.createinteroperable.streetlight;

/**
 * A Streetlight block entity of either grid, as {@link StreetlightRenderer}
 * sees it: whether it draws from a Utility Pole's streetlighting pins (then the
 * flat feed arm to the pole is drawn).
 */
public interface PoleFed {
    boolean isPoleFed();
}
