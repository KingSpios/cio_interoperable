package com.cio.createinteroperable.cee.display;

/**
 * Implemented on every transformer block entity a Display Link can read: CEE's Transformer and
 * Transformer Core (by mixin, their voltages are protected) and CIO's own Compact Transformer.
 */
public interface CeeTransformerVoltages {
    /** Primary-side voltage, V. */
    double cio$primaryVoltage();

    /** Secondary-side voltage, V. */
    double cio$secondaryVoltage();

    /** Power passing through, W. */
    double cio$power();
}
