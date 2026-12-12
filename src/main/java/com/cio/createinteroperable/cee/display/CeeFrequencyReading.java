package com.cio.createinteroperable.cee.display;

/** Implemented (by mixin) on CEE's Frequency Meter block entity so CIO can read its protected frequency. */
public interface CeeFrequencyReading {
    /** The measured mains frequency, Hz. */
    float cio$frequency();
}
