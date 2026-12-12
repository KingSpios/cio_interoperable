package com.cio.createinteroperable.urbandecor;

/**
 * An Urban Decor appliance with a power switch of its own, like Refurbished
 * Furniture's stove and microwave have in their GUIs: the oven, the microwave and
 * the stove (their block entity mixins implement it). A switched-off appliance
 * neither cooks nor draws power. The power rocker of CIO's cooker screen
 * ({@link UrbanCookerScreen}) shows and flips it through {@link UrbanCookerMenu}'s button.
 */
public interface UrbanSwitchable {

    /** Whether the switch is on (it starts on). */
    boolean cio$switchedOn();

    void cio$setSwitchedOn(boolean on);

    /** Whether a Power Kit powers the appliance right now (shown by the switch's lamp). */
    boolean cio$switchPowered();
}
