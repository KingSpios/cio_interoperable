package com.cio.createinteroperable.radio;

import org.jetbrains.annotations.Nullable;

/** What a {@link RadioDeviceSource} may read of reception after a scan, to show it on its blocks. */
public interface ReceptionView {

    /** Whether the listener at {@code place} heard anything lately. */
    boolean hearing(RadioPlace place);

    /** The name of the station the listener at {@code place} heard lately on its own channel; null for none. */
    @Nullable
    String stationName(RadioPlace place);
}
