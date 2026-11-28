package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.WATER;
import static com.fleetops.strategy.route.RouteFixtures.assertSafeRoute;
import static com.fleetops.strategy.route.RouteFixtures.inactiveZone;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class VisibilityGraphRouteStrategyTest {

    private final VisibilityGraphRouteStrategy strategy = new VisibilityGraphRouteStrategy();

    /** A zone across the whole corridor, reaching over the land on both sides. */
    private static final RestrictedArea STRAIT_BLOCK = zone("Strait block", 1.5, 4.5, 2.5, 5.5);

    private RouteResult route(GeoPoint from, GeoPoint to, RestrictedArea... zones) {
        RouteResult route = strategy.findRoute(from, to, WATER, List.of(zones));
        assertSafeRoute(route, from, to, WATER, List.of(zones));
        return route;
    }

    private NoRouteAvailableException noRoute(GeoPoint from, GeoPoint to, RestrictedArea... zones) {
        return assertThrows(NoRouteAvailableException.class, () -> strategy.findRoute(from, to, WATER, List.of(zones)));
    }

    // --- normal routes -------------------------------------------------------------------------------

    @Test
    void aClearLineIsTheRoute() {
        RouteResult route = route(p(2, 1), p(2, 9));

        assertEquals(List.of(p(2, 1), p(2, 9)), route.getPoints());
        assertEquals(p(2, 1).distanceNmTo(p(2, 9)), route.getDistanceNm(), 1e-9);
        assertTrue(route.getWaypoints().stream().noneMatch(Waypoint::isExitLeg));
    }

    @Test
    void theRouteBendsAtTheCornersOfTheCorridor() {
        RouteResult route = route(p(3.5, 1), p(0.5, 9));

        assertEquals(List.of(p(3.5, 1), p(2.2, 4), p(1.8, 6), p(0.5, 9)), route.getPoints());
        assertTrue(route.getDistanceNm() > p(3.5, 1).distanceNmTo(p(0.5, 9)));
    }

    @Test
    void theRouteIsTheShortestOfTheWaysAroundTheCoast() {
        // From the north-west corner of the east basin to the north-east corner of the west basin:
        // the only way is through the corridor; going along the corridor edges is shortest.
        RouteResult route = route(p(3.9, 6.1), p(3.9, 3.9));

        assertEquals(List.of(p(3.9, 6.1), p(2.2, 6), p(2.2, 4), p(3.9, 3.9)), route.getPoints());
    }

    // --- restricted areas ----------------------------------------------------------------------------

    @Test
    void theRouteGoesAroundAnActiveZone() {
        RestrictedArea reef = zone("Reef", 1, 1.5, 3, 2.5);

        RouteResult route = route(p(2, 0.5), p(2, 3.5), reef);

        assertEquals(4, route.getPoints().size(), "two bends, at margin corners on one side of the zone");
        double direct = p(2, 0.5).distanceNmTo(p(2, 3.5));
        assertTrue(route.getDistanceNm() > direct);
        assertTrue(route.getDistanceNm() < direct * 1.5, "takes the short way round: " + route.getDistanceNm());
    }

    @Test
    void anInactiveZoneIsIgnored() {
        RouteResult route = route(p(2, 0.5), p(2, 3.5), inactiveZone("Old reef", 1, 1.5, 3, 2.5));

        assertEquals(List.of(p(2, 0.5), p(2, 3.5)), route.getPoints());
    }

    @Test
    void aZoneBlockingTheWholeStraitMeansNoRoute() {
        NoRouteAvailableException e = noRoute(p(2, 1), p(2, 9), STRAIT_BLOCK);

        assertEquals("[2.0, 1.0]", e.getOrigin());
        assertEquals("[2.0, 9.0]", e.getDestination());
        assertTrue(e.getMessage().startsWith("No route available"), e.getMessage());
        assertTrue(e.getMessage().contains("block every path"), e.getMessage());
    }

    @Test
    void aBlockedStraitStillAllowsRoutesWithinOneBasin() {
        route(p(0.5, 0.5), p(3.5, 3.5), STRAIT_BLOCK);
        route(p(0.5, 9.5), p(3.5, 6.5), STRAIT_BLOCK);
    }

    @Test
    void deactivatingTheBlockingZoneOpensTheStraitAgain() {
        RestrictedArea block = zone("Strait block", 1.5, 4.5, 2.5, 5.5);
        block.deactivate();

        route(p(2, 1), p(2, 9), block);
    }

    @Test
    void overlappingZonesBlockTogetherEvenIfEachLeavesAGap() {
        RestrictedArea south = zone("South half", 1.5, 4.5, 2.05, 5.5);
        RestrictedArea north = zone("North half", 1.95, 4.6, 2.5, 5.4);

        route(p(2, 1), p(2, 9), south);
        route(p(2, 1), p(2, 9), north);
        noRoute(p(2, 1), p(2, 9), south, north);
    }

    @Test
    void aZoneThatOnlyNarrowsTheCorridorLeavesARoute() {
        RouteResult route = route(p(2, 1), p(2, 9), zone("Half", 1.5, 4.5, 2.0, 5.5));

        assertTrue(route.getPoints().size() > 2);
    }

    // --- start and destination -----------------------------------------------------------------------

    @Test
    void startAndDestinationOnTheBorderOfTheWaterAreAllowed() {
        route(p(0, 0), p(4, 8));       // a corner and a point on the north edge of the east basin
        route(p(0, 2), p(4, 10));      // a point on the south edge and a corner
        route(p(2.2, 5), p(1.8, 5));   // both on the corridor edges
    }

    @Test
    void identicalStartAndDestinationGiveAZeroLengthRoute() {
        RouteResult route = strategy.findRoute(p(2, 2), p(2, 2), WATER, List.of());

        assertEquals(List.of(p(2, 2)), route.getPoints());
        assertEquals(0, route.getDistanceNm());
        assertTrue(route.isFound());
    }

    @Test
    void identicalStartAndDestinationOnTheBorderAreAllowedToo() {
        assertEquals(0, strategy.findRoute(p(0, 0), p(0, 0), WATER, List.of()).getDistanceNm());
    }

    @Test
    void identicalStartAndDestinationInsideAZoneIsNoRoute() {
        noRoute(p(2, 2), p(2, 2), zone("Reef", 1, 1.5, 3, 2.5));
    }

    @Test
    void aStartInsideAZoneIsNoRouteAndNamesTheZone() {
        NoRouteAvailableException e = noRoute(p(2, 2), p(2, 9), zone("Reef", 1, 1.5, 3, 2.5));

        assertTrue(e.getMessage().contains("start point [2.0, 2.0]"), e.getMessage());
        assertTrue(e.getMessage().contains("inside the restricted area Reef"), e.getMessage());
    }

    @Test
    void aDestinationInsideAZoneIsNoRouteAndNamesTheZone() {
        NoRouteAvailableException e = noRoute(p(2, 9), p(2, 2), zone("Reef", 1, 1.5, 3, 2.5));

        assertTrue(e.getMessage().contains("destination point [2.0, 2.0]"), e.getMessage());
        assertTrue(e.getMessage().contains("Reef"), e.getMessage());
    }

    @Test
    void aPointInsideTwoOverlappingZonesNamesBoth() {
        NoRouteAvailableException e = noRoute(p(2, 2), p(2, 9), zone("Reef", 1, 1, 3, 3), zone("Wreck", 1.5, 1.5, 2.5, 2.5));

        assertTrue(e.getMessage().contains("Reef, Wreck"), e.getMessage());
    }

    @Test
    void aStartOnTheEdgeOfAZoneCountsAsInside() {
        noRoute(p(2, 1.5), p(2, 9), zone("Reef", 1, 1.5, 3, 2.5));
    }

    @Test
    void aStartOrDestinationOnLandIsNoRoute() {
        NoRouteAvailableException e = noRoute(p(3, 5), p(2, 9));

        assertTrue(e.getMessage().contains("start point [3.0, 5.0] lies outside the navigable water"), e.getMessage());
        assertTrue(noRoute(p(2, 9), p(-1, 5)).getMessage().contains("destination point"));
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> strategy.findRoute(null, p(2, 9), WATER, List.of()));
        assertThrows(NullPointerException.class, () -> strategy.findRoute(p(2, 1), null, WATER, List.of()));
        assertThrows(NullPointerException.class, () -> strategy.findRoute(p(2, 1), p(2, 9), null, List.of()));
        assertThrows(NullPointerException.class, () -> new VisibilityGraphRouteStrategy(null));
    }
}
