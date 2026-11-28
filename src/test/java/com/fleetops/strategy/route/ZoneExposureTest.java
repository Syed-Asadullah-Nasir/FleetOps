package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.inactiveZone;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ZoneExposureTest {

    private static final GeoPoint WEST = p(1, 0);
    private static final GeoPoint EAST = p(1, 10);
    private static final RouteResult STRAIGHT = RouteResult.of(List.of(WEST, EAST), 0);
    private static final double LEG_NM = WEST.distanceNmTo(EAST);

    @Test
    void aRouteClearOfEveryZoneHasNothingInside() {
        RestrictedArea north = zone("North", 3, 4, 4, 6);

        assertEquals(0.0, ZoneExposure.insideNm(STRAIGHT, List.of(north)));
    }

    @Test
    void aLegThroughAZoneCountsTheShareInsideIt() {
        RestrictedArea middle = zone("Middle", 0.5, 4, 1.5, 6);

        assertEquals(0.2 * LEG_NM, ZoneExposure.insideNm(STRAIGHT, List.of(middle)), 1e-6);
    }

    @Test
    void theLegsInsideAreAddedUp() {
        RestrictedArea middle = zone("Middle", 0.5, 4, 1.5, 6);
        GeoPoint turn = p(1, 5);
        RouteResult twoLegs = RouteResult.of(List.of(WEST, turn, EAST), 0);
        double expected = 0.2 * WEST.distanceNmTo(turn) + 0.2 * turn.distanceNmTo(EAST);

        assertEquals(expected, ZoneExposure.insideNm(twoLegs, List.of(middle)), 1e-6);
    }

    @Test
    void overlappingZonesCountOnlyOnce() {
        RestrictedArea first = zone("First", 0.5, 4, 1.5, 6);
        RestrictedArea second = zone("Second", 0.5, 5, 1.5, 7);

        assertEquals(0.3 * LEG_NM, ZoneExposure.insideNm(STRAIGHT, List.of(first, second)), 1e-6);
    }

    @Test
    void inactiveZonesAreIgnored() {
        RestrictedArea off = inactiveZone("Off", 0.5, 4, 1.5, 6);

        assertEquals(0.0, ZoneExposure.insideNm(STRAIGHT, List.of(off)));
    }

    @Test
    void aRouteThatStaysInsideCountsWhole() {
        RestrictedArea big = zone("Big", 0, -1, 2, 11);

        assertEquals(LEG_NM, ZoneExposure.insideNm(STRAIGHT, List.of(big)), 1e-6);
    }

    @Test
    void aSinglePointOrARouteNotFoundHasNothingInside() {
        RestrictedArea big = zone("Big", 0, -1, 2, 11);

        assertEquals(0.0, ZoneExposure.insideNm(RouteResult.of(List.of(WEST), 0), List.of(big)));
        assertEquals(0.0, ZoneExposure.insideNm(RouteResult.notFound("none"), List.of(big)));
    }

    @Test
    void afterTheExitLegOnlyALaterEntryCounts() {
        RestrictedArea west = zone("West", 0.5, -1, 1.5, 1);
        RestrictedArea east = zone("East", 0.5, 9, 1.5, 11);
        GeoPoint start = p(1, 0);
        GeoPoint safe = p(1, 1.1);
        RouteResult exitOnly = RouteResult.of(List.of(start, safe, p(1, 5)), 2);
        RouteResult intoTheEast = RouteResult.of(List.of(start, safe, EAST), 2);

        assertEquals(0.0, ZoneExposure.insideNmAfterExitLeg(exitOnly, List.of(west, east)), 1e-9);
        assertEquals(safe.distanceNmTo(EAST) / 8.9, ZoneExposure.insideNmAfterExitLeg(intoTheEast, List.of(west, east)), 1e-6);
        assertEquals(ZoneExposure.insideNm(STRAIGHT, List.of(west)), ZoneExposure.insideNmAfterExitLeg(STRAIGHT, List.of(west)));
    }

    @Test
    void missingArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> ZoneExposure.insideNm(null, List.of()));
        assertThrows(NullPointerException.class, () -> ZoneExposure.insideNm(STRAIGHT, null));
    }
}
