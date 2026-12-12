package com.cio.createinteroperable.cee.display;

/**
 * CEE's Voltage Regulator, by mixin (its readings are protected). Primary = input voltage,
 * secondary = output voltage, so the transformer source's modes work unchanged. In a stack of
 * regulators only the bottom block carries the readings; {@link CeeRegulatorDisplaySource} walks down to it.
 */
public interface CeeRegulatorReading extends CeeTransformerVoltages {
}
