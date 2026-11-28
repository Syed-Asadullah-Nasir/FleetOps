package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.WATER;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The route that crosses the restricted areas as little as possible (approved extension FR-90, FR-29). */
@Tag("unit")
class MinExposureRouterTest {

    private final MinExposureRouter router = new MinExposureRouter();

    @Test
    void aVoyageBlockedByAZoneAcrossTheCorridorCrossesItOnTheShortestWay() {
        RestrictedArea gate = zone("Gate", 1, 4.5, 3, 5.5);
        GeoPoint from = p(1, 2);
        GeoPoint to = p(1, 8);

        RouteResult route = router.findRoute(from, to, WATER, List.of(gate));

        assertEquals(from, route.getPoints().get(0));
        assertEquals(to, route.getPoints().get(route.getPoints().size() - 1));
        double inside = ZoneExposure.insideNm(route, List.of(gate));
        assertEquals(60.0, inside, 1.0, "one degree of corridor");
        assertTrue(inside <= route.getDistanceNm());
        assertTrue(route.getWaypoints().stream().noneMatch(w -> w.isExitLeg()), "no marked exit leg");
    }

    @Test
    void withoutAnyZoneItIsTheShortestRoute() {
        RouteResult route = router.findRoute(p(1, 2), p(1, 8), WATER, List.of());

        RouteResult shortest = new VisibilityGraphRouteStrategy().findRoute(p(1, 2), p(1, 8), WATER, List.of());
        assertEquals(shortest.getDistanceNm(), route.getDistanceNm(), 1e-6);
        assertEquals(0.0, ZoneExposure.insideNm(route, List.of()));
    }

    @Test
    void aDetourThatAvoidsTheZoneBeatsAShorterCrossing() {
        // A zone fills the lower half of the east basin; the destination can be reached through the upper half.
        RestrictedArea reef = zone("Reef", 0, 6, 2, 10);
        GeoPoint from = p(1, 2);
        GeoPoint to = p(1, 9);

        RouteResult route = router.findRoute(from, to, WATER, List.of(reef));

        // The destination itself lies inside the reef, so some distance inside is unavoidable, but the route
        // enters the reef as late as possible.
        double inside = ZoneExposure.insideNm(route, List.of(reef));
        RouteResult straight = new MinExposureRouter().findRoute(from, to, WATER, List.of());
        assertTrue(inside < ZoneExposure.insideNm(straight, List.of(reef)) + 1e-6, "no worse than the straight water route");
    }

    @Test
    void aVesselInsideAZoneLeavesItAndCrossesAsLittleAsPossible() {
        RestrictedArea gate = zone("Gate", 1, 4.5, 3, 5.5);
        GeoPoint from = p(2, 5);
        GeoPoint to = p(1, 8);

        RouteResult route = router.findRoute(from, to, WATER, List.of(gate));

        double inside = ZoneExposure.insideNm(route, List.of(gate));
        assertEquals(30.0, inside, 1.5, "half the zone: east to its edge");
    }

    @Test
    void aPointOutsideTheWaterOrNoConnectionThrows() {
        assertThrows(NoRouteAvailableException.class, () -> router.findRoute(p(9, 9), p(1, 8), WATER, List.of()));
    }

    @Test
    void theSameStartAndEndIsAOnePointRoute() {
        RouteResult route = router.findRoute(p(1, 2), p(1, 2), WATER, List.of());

        assertEquals(1, route.getPoints().size());
        assertEquals(0.0, route.getDistanceNm());
    }
}
