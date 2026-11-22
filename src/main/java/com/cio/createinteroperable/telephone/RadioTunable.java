package com.cio.createinteroperable.telephone;

/**
 * A block tuned like a radio phone that isn't a phone itself (the Radio Telephone
 * Interconnect): {@link RadioTuningPacket} sets it the same way.
 */
public interface RadioTunable {

    RadioTuning radioTuning();

    void setRadioTuning(RadioTuning tuning);
}
