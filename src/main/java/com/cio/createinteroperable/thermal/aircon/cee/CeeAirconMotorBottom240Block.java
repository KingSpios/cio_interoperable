package com.cio.createinteroperable.thermal.aircon.cee;

/** Legacy 240 V Electro Energetics Aircon Motor, kept only for existing worlds - see {@code AirconMotorBottom240Block}. */
public class CeeAirconMotorBottom240Block extends CeeAirconMotorBottomBlock {
    public CeeAirconMotorBottom240Block(Properties properties) {
        super(properties);
    }

    @Override
    public int defaultVoltageIndex() {
        return 1;
    }
}
