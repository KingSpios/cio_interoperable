package com.cio.createinteroperable.urbandecor;

/**
 * Urban Decor's fridge and freezer as powered appliances: what their node mixin
 * ({@code UrbanColdNodeMixin}, on Urban Decor's storage block entity, shared with cupboards
 * and the like) lets the rest of CIO ask. Only a fridge or freezer answers true.
 */
public interface UrbanCold {

    /** Whether this storage block entity is a fridge or freezer (a cupboard is not). */
    boolean cio$isCold();

    /** Whether a Power Kit powers it right now; also makes sure its node is on the grid. */
    boolean cio$coldPowered();

    /** Whether it is cooling: switched on and powered. Only then it works on what is in it and hums. */
    boolean cio$coldRunning();
}
