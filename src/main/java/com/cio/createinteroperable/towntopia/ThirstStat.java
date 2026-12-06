package com.cio.createinteroperable.towntopia;

/**
 * The thirst value {@code VillagerStatsThirstMixin} adds to TownTopia's {@code VillagerStats} (cast the stats object to
 * this through {@code Object}). 0-100, 100 = not thirsty; saved with the stats under the tag {@code cio_thirst}.
 */
public interface ThirstStat {
    float cio$thirst();

    void cio$setThirst(float value);

    /** Game time of the last drain step (0 = none yet), so the drain follows time and not how often it is called. */
    long cio$lastDrain();

    void cio$setLastDrain(long gameTime);
}
