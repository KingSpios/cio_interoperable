package com.cio.createinteroperable.streetlight;

/** A Streetlight block entity (either grid) that projects light blocks below itself. */
public interface ProjectingLamp {
    /** The ground under the lamp changed: re-project soon. */
    void requestReproject();
}
