package com.fleetops.ui.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.dispatcher.DispatcherText;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The words of the fuel panel, from the service's reserve and range (FR-33, FR-34). */
@Tag("unit")
class FuelFactsTest {

    @Test
    void reserveAndRangeAreWordedAndRoundedAsOnTheDispatcherSide() {
        FuelFacts facts = new FuelFacts(500, 7099.6);

        assertEquals("500 t", facts.reserve());
        assertEquals("7,100 NM", facts.range());
        assertEquals("Fuel range: 7,100 NM with the fuel above the reserve.", DispatcherText.fuelRange(facts.rangeNm()),
                "the same number the Dispatcher sees");
        assertFalse(facts.belowReserve());
    }

    @Test
    void noFuelAboveTheReserveIsSaidAndWarned() {
        FuelFacts facts = new FuelFacts(500, 0);

        assertEquals("0 NM (no fuel above the reserve)", facts.range());
        assertTrue(facts.belowReserve());
    }

    @Test
    void aVesselThatBurnsNoFuelHasAnUnlimitedRange() {
        FuelFacts facts = new FuelFacts(0, Double.POSITIVE_INFINITY);

        assertEquals("Unlimited: this vessel burns no fuel", facts.range());
        assertFalse(facts.belowReserve());
    }
}
