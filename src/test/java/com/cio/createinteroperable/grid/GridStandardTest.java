package com.cio.createinteroperable.grid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GridStandardTest {

    @Test
    void centresScaleTogether() {
        assertEquals(12.0, GridStandard.V12_120.lowCentre());
        assertEquals(120.0, GridStandard.V12_120.mainsCentre());
        assertEquals(24.0, GridStandard.V24_240.lowCentre());
        assertEquals(240.0, GridStandard.V24_240.mainsCentre());
        assertEquals(30.0, GridStandard.V300.lowCentre());
        assertEquals(300.0, GridStandard.V300.mainsCentre());
    }

    @Test
    void offLeavesPowerGridBulbsAsShipped() {
        assertEquals(12f, GridStandard.OFF.pgBulbRating(12f));
        assertEquals(120f, GridStandard.OFF.pgBulbRating(120f));
        assertEquals(240f, GridStandard.OFF.pgBulbRating(240f));
        assertEquals(300.0, GridStandard.OFF.ceeBulbRating());
    }

    @Test
    void everyMainsBulbMovesToTheMainsCentre() {
        assertEquals(12f, GridStandard.V12_120.pgBulbRating(12f));
        assertEquals(120f, GridStandard.V12_120.pgBulbRating(120f));
        assertEquals(120f, GridStandard.V12_120.pgBulbRating(240f));
        assertEquals(120.0, GridStandard.V12_120.ceeBulbRating());

        assertEquals(24f, GridStandard.V24_240.pgBulbRating(12f));
        assertEquals(240f, GridStandard.V24_240.pgBulbRating(120f));
        assertEquals(240f, GridStandard.V24_240.pgBulbRating(240f));
        assertEquals(240.0, GridStandard.V24_240.ceeBulbRating());

        assertEquals(30f, GridStandard.V300.pgBulbRating(12f));
        assertEquals(300f, GridStandard.V300.pgBulbRating(120f));
        assertEquals(300f, GridStandard.V300.pgBulbRating(240f));
        assertEquals(300.0, GridStandard.V300.ceeBulbRating());
    }

    @Test
    void unloadedConfigBehavesAsShipped() {
        assertEquals(GridStandard.OFF, GridStandard.current());
        assertEquals(12.0, GridStandard.lowVolts());
        assertEquals(120.0, GridStandard.mainsVolts());
        assertEquals(98.0, GridStandard.mains(98.0));
        assertEquals(331.0, GridStandard.mainsMax(331.0));
        assertEquals(252.0, GridStandard.lowBand(252.0, GridStandard.BAND_LIMIT));
        assertEquals(264.0, GridStandard.mainsBand(264.0, GridStandard.BAND_LIMIT));
        assertEquals("12-240", GridStandard.lowRangeText());
        assertEquals("12-240", GridStandard.mainsRangeText());
        assertEquals(60.0, GridStandard.cceeSpeaker(60.0));
        assertEquals(110.0, GridStandard.scaled(110.0));
        assertEquals(1.0, GridStandard.ceeFactor());
        assertEquals(300.0, GridStandard.creativeBatteryVolts(300.0));
    }

    @Test
    void wideRangeFollowsLowAndMainsCentres() {
        assertEquals("12-240", GridStandard.OFF.wideRangeText());
        assertEquals(10.5, GridStandard.OFF.widePowered());
        assertEquals(252.0, GridStandard.OFF.wideLimit());
        assertEquals("12-120", GridStandard.V12_120.wideRangeText());
        assertEquals("24-240", GridStandard.V24_240.wideRangeText());
        assertEquals("30-300", GridStandard.V300.wideRangeText());
        assertEquals(21.0, GridStandard.V24_240.widePowered(), 1e-9);
        assertEquals(264.0, GridStandard.V24_240.wideLimit(), 1e-9);
        assertEquals(10.5, GridStandard.V12_120.widePowered(), 1e-9);
        assertEquals(132.0, GridStandard.V12_120.wideLimit(), 1e-9);
        assertEquals(26.25, GridStandard.V300.widePowered(), 1e-9);
        assertEquals(330.0, GridStandard.V300.wideLimit(), 1e-9);
    }
}
