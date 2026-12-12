package com.cio.createinteroperable.radio;

import com.cio.createinteroperable.telephone.PhoneLineFilter;

/** Which channels a listener hears besides its own, and how well. */
public enum Selectivity {
    /** Its own channel only (Radio Telephones, a modem's speakers). */
    EXACT,
    /** Its own channel, and the ones either side at {@link PhoneLineFilter#POOR} quality (a radio receiver). */
    ADJACENT;

    /** The line quality a signal sent on {@code sent} is heard at when tuned to {@code tuned}; 0 for not at all. */
    public float quality(int tuned, int sent) {
        int off = Math.abs(tuned - sent);
        if (off == 0) {
            return PhoneLineFilter.FULL;
        }
        return this == ADJACENT && off == 1 ? PhoneLineFilter.POOR : 0f;
    }
}
