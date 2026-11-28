package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.WATER;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Uses the two basins of {@link RouteFixtures}: west lng 0-4, east lng 6-10, corridor at lat 1.8-2.2. */
@Tag("unit")
class LeastExposureRouterTest {

    /** A zone in the middle of the west basin. */
    private static final RestrictedArea WEST_ZONE = zone("West", 1, 1, 3, 3);

    /** A zone in the middle of the east basin. */
    private static final RestrictedArea EAST_ZONE = zone("East", 1, 7, 3, 9);

    /** Tolerance for distances measured to an edge: the safe point lies 0.005 degrees beyond it. */
    private static final double EDGE_NM = 0.5;

    private final LeastExposureRouter router = new LeastExposureRouter();

    @Test
    void aStartInsideLeavesByTheNearestEdgeAndThenAvoidsTheZone() {
        GeoPoint from = p(2, 2.6);
        GeoPoint to = p(2, 0.5);

        RouteResult route = router.findRoute(from, to, WATER, List.of(WEST_ZONE));

        ends(route, from, to);
        assertTrue(route.getWaypoints().get(0).isExitLeg(), "the route starts with the exit leg");
        assertEquals(from.distanceNmTo(p(2, 3)), ZoneExposure.insideNm(route, List.of(WEST_ZONE)), EDGE_NM,
                "only the way out to the east edge lies inside, not the straight line across the zone");
    }

    @Test
    void aStartInAZoneAcrossTheStraitLeavesTowardsTheSideOfTheDestination() {
        RestrictedArea strait = zone("Strait", 1.5, 4.5, 2.5, 5.5);
        GeoPoint from = p(2, 5.3);
        GeoPoint to = p(2, 1);

        RouteResult route = router.findRoute(from, to, WATER, List.of(strait));

        ends(route, from, to);
        assertTrue(route.getWaypoints().get(1).isExitLeg(), "the way out to the west is the marked exit leg");
        assertTrue(route.getPoints().get(1).getLng() < 4.5, "it leaves by the west end, not the nearer east end");
        assertEquals(0.0, ZoneExposure.insideNmAfterExitLeg(route, List.of(strait)), 1e-6);
    }

    @Test
    void onATieTheRouteWithTheMarkedExitLegIsKept() {
        GeoPoint from = p(2, 2.6);
        GeoPoint to = p(2, 3.5);

        RouteResult route = router.findRoute(from, to, WATER, List.of(WEST_ZONE));

        assertTrue(route.getWaypoints().get(0).isExitLeg(),
                "the straight line east is as good as the exit leg, so the marked exit leg is kept");
    }

    @Test
    void aDestinationCloseByInTheSameZoneIsReachedDirectly() {
        GeoPoint from = p(2, 2);
        GeoPoint to = p(2.1, 2);

        RouteResult route = router.findRoute(from, to, WATER, List.of(WEST_ZONE));

        assertEquals(List.of(from, to), route.getPoints());
        assertEquals(from.distanceNmTo(to), ZoneExposure.insideNm(route, List.of(WEST_ZONE)), 1e-6);
    }

    @Test
    void aDestinationFarAcrossTheSameZoneIsReachedAroundIt() {
        GeoPoint from = p(2, 2.9);
        GeoPoint to = p(2, 1.1);

        RouteResult route = router.findRoute(from, to, WATER, List.of(WEST_ZONE));

        ends(route, from, to);
        double expected = from.distanceNmTo(p(2, 3)) + to.distanceNmTo(p(2, 1));
        assertEquals(expected, ZoneExposure.insideNm(route, List.of(WEST_ZONE)), 2 * EDGE_NM,
                "out by the east edge, around, and in by the west edge");
        assertTrue(route.getDistanceNm() > from.distanceNmTo(to), "the way around is longer than the straight line");
    }

    @Test
    void aDestinationInAnotherZoneGetsAnExitLegAndAnEntryLeg() {
        GeoPoint from = p(2, 1.1);
        GeoPoint to = p(2, 8.9);
        List<RestrictedArea> zones = List.of(WEST_ZONE, EAST_ZONE);

        RouteResult route = router.findRoute(from, to, WATER, zones);

        ends(route, from, to);
        assertTrue(route.getWaypoints().get(0).isExitLeg());
        double expected = from.distanceNmTo(p(2, 1)) + to.distanceNmTo(p(2, 9));
        assertEquals(expected, ZoneExposure.insideNm(route, zones), 2 * EDGE_NM);
    }

    @Test
    void withoutSafeWaterTheRouteGoesThroughTheZone() {
        RestrictedArea everywhere = zone("Everywhere", -1, -1, 5, 11);
        GeoPoint from = p(1, 2);
        GeoPoint to = p(1, 8);

        RouteResult route = router.findRoute(from, to, WATER, List.of(everywhere));

        ends(route, from, to);
        assertFalse(route.getWaypoints().get(0).isExitLeg(), "there is no exit leg without safe water");
        assertEquals(route.getDistanceNm(), ZoneExposure.insideNm(route, List.of(everywhere)), 1e-6);
    }

    @Test
    void outsideEveryZoneItIsTheNormalRoute() {
        GeoPoint from = p(0.5, 0.5);
        GeoPoint to = p(0.5, 9.5);
        List<RestrictedArea> zones = List.of(WEST_ZONE);

        RouteResult route = router.findRoute(from, to, WATER, zones);

        assertEquals(new VisibilityGraphRouteStrategy().findRoute(from, to, WATER, zones).getPoints(), route.getPoints());
        assertEquals(0.0, ZoneExposure.insideNm(route, zones));
    }

    @Test
    void aPointOutsideTheWaterHasNoRoute() {
        GeoPoint land = p(3, 5);

        assertThrows(NoRouteAvailableException.class, () -> router.findRoute(p(2, 2), land, WATER, List.of(WEST_ZONE)));
    }

    @Test
    void missingArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> new LeastExposureRouter((RouteStrategy) null));
        assertThrows(NullPointerException.class, () -> router.findRoute(null, p(1, 1), WATER, List.of()));
    }

    private static void ends(RouteResult route, GeoPoint from, GeoPoint to) {
        List<GeoPoint> points = route.getPoints();
        assertEquals(from, points.get(0));
        assertEquals(to, points.get(points.size() - 1));
    }
}
