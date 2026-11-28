package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.MarkerRules.Facts;
import com.fleetops.service.fleet.MarkerRules.Marker;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class MarkerRulesTest {

    /** Builds the facts; the arguments read like the record's fields. */
    private static Marker marker(boolean help, boolean inZone, boolean lowFuel, boolean blocked, boolean atPort,
            boolean atDestination, boolean waiting) {
        return MarkerRules.marker(new Facts(help, inZone, lowFuel, blocked, atPort, atDestination, waiting));
    }

    @Test
    void arrivedAtItsDestinationPortIsNormalWithTheAnchor() {
        assertEquals(new Marker(VesselState.NORMAL, true, false), marker(false, false, false, true, true, true, true));
    }

    @Test
    void shelteringAtAPortOutsideAZoneIsVioletWithTheAnchor() {
        assertEquals(new Marker(VesselState.SHELTERING, true, false), marker(false, false, false, true, true, false, true));
    }

    @Test
    void dockedInsideAZoneIsRedWithTheAnchorBecauseFr67TakesPrecedence() {
        assertEquals(new Marker(VesselState.ROUTE_BLOCKED, true, false), marker(false, true, false, true, true, false, true));
    }

    @Test
    void atSeaInsideAZoneIsRed() {
        assertEquals(new Marker(VesselState.ROUTE_BLOCKED, false, false), marker(false, true, false, false, false, false, false));
    }

    @Test
    void lowFuelOutsideAZoneIsOrangeWithTheDroplet() {
        assertEquals(new Marker(VesselState.LOW_FUEL, false, true), marker(false, false, true, false, false, false, false));
    }

    @Test
    void lowFuelInsideAZoneIsRedWithTheDroplet() {
        assertEquals(new Marker(VesselState.ROUTE_BLOCKED, false, true), marker(false, true, true, false, false, false, false));
    }

    @Test
    void lowFuelWhileDockedShowsBothBadges() {
        assertEquals(new Marker(VesselState.LOW_FUEL, true, true), marker(false, false, true, true, true, false, true));
    }

    @Test
    void helpRequestedOverridesEveryOtherColour() {
        assertEquals(VesselState.HELP_REQUESTED, marker(true, true, true, true, true, false, true).state());
        assertEquals(VesselState.HELP_REQUESTED, marker(true, false, false, false, true, false, true).state());
        assertEquals(new Marker(VesselState.HELP_REQUESTED, true, true), marker(true, true, true, true, true, true, true));
    }

    @Test
    void notNearAnyPortHasNoAnchorAndFollowsTheUsualColours() {
        assertEquals(new Marker(VesselState.NORMAL, false, false), marker(false, false, false, false, false, false, false));
        assertEquals(new Marker(VesselState.ROUTE_BLOCKED, false, false), marker(false, false, false, true, false, false, true));
    }

    @Test
    void aVesselAtAPortWhoseVoyageIsReadyToGoIsNormal() {
        assertEquals(VesselState.NORMAL, marker(false, false, false, false, true, false, false).state());
    }

    @Test
    void theMostUrgentStateFollowsTheMarkerPriority() {
        assertEquals(VesselState.HELP_REQUESTED, MarkerRules.mostUrgent(java.util.List.of(VesselState.NORMAL,
                VesselState.LOW_FUEL, VesselState.HELP_REQUESTED, VesselState.ROUTE_BLOCKED)));
        assertEquals(VesselState.ROUTE_BLOCKED, MarkerRules.mostUrgent(java.util.List.of(VesselState.SHELTERING,
                VesselState.LOW_FUEL, VesselState.ROUTE_BLOCKED)));
        assertEquals(VesselState.LOW_FUEL, MarkerRules.mostUrgent(java.util.List.of(VesselState.SHELTERING,
                VesselState.NORMAL, VesselState.LOW_FUEL)));
        assertEquals(VesselState.SHELTERING, MarkerRules.mostUrgent(java.util.List.of(VesselState.NORMAL,
                VesselState.SHELTERING)));
        assertEquals(VesselState.NORMAL, MarkerRules.mostUrgent(java.util.List.of(VesselState.NORMAL)));
        assertEquals(VesselState.NORMAL, MarkerRules.mostUrgent(java.util.List.of()));
    }
}
