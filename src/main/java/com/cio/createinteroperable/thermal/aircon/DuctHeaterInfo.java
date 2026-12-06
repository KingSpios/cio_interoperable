package com.cio.createinteroperable.thermal.aircon;

/**
 * Implemented by both Duct Heater block entities (Power Grid and Electro Energetics), so the always-loaded HVAC code
 * ({@link AirconNetwork}, {@link AirconMotorUnit}) finds them without touching either electrical mod.
 */
public interface DuctHeaterInfo {
    DuctHeaterCore core();
}
