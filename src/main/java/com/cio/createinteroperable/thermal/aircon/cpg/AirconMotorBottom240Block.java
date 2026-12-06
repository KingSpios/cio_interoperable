package com.cio.createinteroperable.thermal.aircon.cpg;

/**
 * Legacy 240 V Power Grid Aircon Motor. The supply voltage is picked on the motor's screen now, so this exists only so
 * worlds that already contain it keep working; it is no longer offered and starts on 240 V.
 */
public class AirconMotorBottom240Block extends AirconMotorBottomBlock {
    public AirconMotorBottom240Block(Properties properties) {
        super(properties);
    }

    @Override
    public int defaultVoltageIndex() {
        return 1;
    }
}
