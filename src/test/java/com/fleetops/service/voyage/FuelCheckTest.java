package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FuelCheckTest {

    @Test
    void enoughFuelCoversTheEstimatePlusTheReserve() {
        FuelCheck check = new FuelCheck(300, 100, 500);

        assertEquals(400, check.requiredT());
        assertTrue(check.isSufficient());
        assertEquals(0, check.shortfallT());
    }

    @Test
    void fuelExactlyEqualToTheNeedIsSufficient() {
        FuelCheck check = new FuelCheck(300, 100, 400);

        assertTrue(check.isSufficient());
        assertEquals(0, check.shortfallT());
    }

    @Test
    void fuelThatCoversTheEstimateButNotTheReserveIsNotSufficient() {
        FuelCheck check = new FuelCheck(300, 100, 350);

        assertFalse(check.isSufficient());
        assertEquals(50, check.shortfallT(), 1e-9);
    }

    @Test
    void fuelThatCannotEvenCoverTheEstimateShowsTheFullShortfall() {
        FuelCheck check = new FuelCheck(900, 100, 750);

        assertFalse(check.isSufficient());
        assertEquals(250, check.shortfallT(), 1e-9);
    }

    @Test
    void aRouteOfLengthZeroOnlyNeedsTheReserve() {
        assertTrue(new FuelCheck(0, 100, 100).isSufficient());
        assertFalse(new FuelCheck(0, 100, 99.99).isSufficient());
    }

    @Test
    void anEmptyTankIsNeverSufficientWithAReserve() {
        FuelCheck check = new FuelCheck(10, 100, 0);

        assertFalse(check.isSufficient());
        assertEquals(110, check.shortfallT(), 1e-9);
    }
}
