package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.WATER;
import static com.fleetops.strategy.route.RouteFixtures.assertSafeRoute;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ExitRouteStrategyTest {

    private static final double M = RouteGraphBuilder.DEFAULT_ZONE_MARGIN_DEG;
    private static final RestrictedArea REEF = zone("Reef", 1, 1.5, 3, 2.5);

    private final ExitRouteStrategy strategy = new ExitRouteStrategy();

    private static void assertNear(GeoPoint expected, GeoPoint actual) {
        assertEquals(expected.getLat(), actual.getLat(), 1e-9, "latitude of " + actual);
        assertEquals(expected.getLng(), actual.getLng(), 1e-9, "longitude of " + actual);
    }

    /**
     * The nearest points of the zone's edge lie behind land, so the vessel leaves through the corridor mouth: the
     * exit ends where a clear straight line first leaves the zone, not at a corner far beyond it.
     */
    @Test
    void theExitLegEndsWhereAClearLineFirstLeavesTheZoneNotFarBeyond() {
        RestrictedArea basin = zone("Basin", 0, 6, 4, 8);
        GeoPoint vessel = p(3.5, 6.2);

        RouteResult leg = strategy.findRoute(vessel, null, WATER, List.of(basin));

        GeoPoint end = leg.getPoints().get(1);
        assertEquals(5.995, end.getLng(), 1e-9, "on the west edge, at the corridor mouth");
        assertTrue(end.getLat() >= 1.8 && end.getLat() <= 2.2, "inside the corridor: " + end);
        assertFalse(basin.contains(end));
        double inside = ZoneExposure.insideNm(leg, List.of(basin));
        assertTrue(inside < 90, "about 81 NM, where leaving to the east takes 108 NM: " + inside);
        assertTrue(leg.getDistanceNm() - inside < 3.0, "the hold point is at the zone edge, not 30 NM beyond it: total " + leg.getDistanceNm() + ", inside " + inside + ", end " + end);
    }

    @Test
    void aVesselInsideAZoneLeavesByTheNearestEdgeAndThenFollowsTheNormalRoute() {
        GeoPoint vessel = p(2, 2.4);

        RouteResult route = strategy.findRoute(vessel, p(2, 9), WATER, List.of(REEF));

        assertSafeRoute(route, vessel, p(2, 9), WATER, List.of(REEF));
        List<GeoPoint> points = route.getPoints();
        assertNear(p(2, 2.5 + M), points.get(1));
        assertEquals(List.of(true, true, false), route.getWaypoints().stream().map(Waypoint::isExitLeg).toList());
        assertFalse(REEF.contains(points.get(1)), "the exit leg ends outside the zone");
        assertEquals(vessel.distanceNmTo(points.get(1)) + points.get(1).distanceNmTo(p(2, 9)), route.getDistanceNm(), 1e-6);
    }

    @Test
    void theExitLegIsShortWhenTheVesselIsNearTheEdge() {
        RouteResult route = strategy.findRoute(p(1.1, 2.0), p(0.5, 0.5), WATER, List.of(REEF));

        assertNear(p(1 - M, 2.0), route.getPoints().get(1));
        assertTrue(p(1.1, 2.0).distanceNmTo(route.getPoints().get(1)) < 7, "about 0.105 degrees, 6.3 NM");
    }

    @Test
    void theNormalRouteAfterTheExitGoesAroundTheZone() {
        // Leaves to the west, then must pass the zone on its way east.
        RouteResult route = strategy.findRoute(p(2, 1.55), p(2, 3.5), WATER, List.of(REEF));

        assertSafeRoute(route, p(2, 1.55), p(2, 3.5), WATER, List.of(REEF));
        assertNear(p(2, 1.5 - M), route.getPoints().get(1));
        assertTrue(route.getPoints().size() > 3, "bends around the zone after the exit");
    }

    @Test
    void withoutADestinationTheRouteIsOnlyTheExitLeg() {
        RouteResult route = strategy.findRoute(p(2, 2.4), null, WATER, List.of(REEF));

        assertEquals(2, route.getPoints().size());
        assertTrue(route.getWaypoints().stream().allMatch(Waypoint::isExitLeg));
    }

    @Test
    void aVesselOutsideEveryZoneGetsTheNormalRoute() {
        RouteStrategy next = mock(RouteStrategy.class);
        RouteResult normal = RouteResult.of(List.of(p(2, 1), p(2, 9)), 0);
        when(next.findRoute(p(2, 1), p(2, 9), WATER, List.of(REEF))).thenReturn(normal);

        RouteResult route = new ExitRouteStrategy(new RouteGraphBuilder(), next).findRoute(p(2, 1), p(2, 9), WATER, List.of(REEF));

        assertEquals(normal, route);
    }

    @Test
    void aVesselOutsideEveryZoneWithoutADestinationStaysWhereItIs() {
        RouteResult route = strategy.findRoute(p(2, 1), null, WATER, List.of(REEF));

        assertEquals(List.of(p(2, 1)), route.getPoints());
    }

    @Test
    void theNextStrategyStartsAtTheEndOfTheExitLeg() {
        RouteStrategy next = mock(RouteStrategy.class);
        when(next.findRoute(any(), any(), any(), any())).thenAnswer(call ->
                RouteResult.of(List.of(call.getArgument(0), call.getArgument(1)), 0));

        RouteResult route = new ExitRouteStrategy(new RouteGraphBuilder(), next).findRoute(p(2, 2.4), p(2, 9), WATER, List.of(REEF));

        assertEquals(3, route.getPoints().size());
        verify(next).findRoute(route.getPoints().get(1), p(2, 9), WATER, List.of(REEF));
    }

    @Test
    void aNearestPointAcrossLandIsSkipped() {
        // Covers the corridor and the east basin except a strip in the far east. From near the west wall
        // of the east basin the nearest free water is in the west basin, but only across land.
        RestrictedArea east = zone("East", -1, 4.0, 4.5, 9.9);

        RouteResult route = strategy.findRoute(p(3, 6.05), null, WATER, List.of(east));

        assertNear(p(3, 9.9 + M), route.getPoints().get(1));
    }

    @Test
    void noExitPathIsNoRoute() {
        RestrictedArea everything = zone("Everything", -1, -1, 5, 11);

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class,
                () -> strategy.findRoute(p(2, 2), p(2, 9), WATER, List.of(everything)));

        assertTrue(e.getMessage().contains("no way out of the restricted area Everything"), e.getMessage());
    }

    @Test
    void anExitIntoABasinCutOffByAnotherZoneIsNoRoute() {
        RestrictedArea strait = zone("Strait block", 1.5, 4.5, 2.5, 5.5);

        assertThrows(NoRouteAvailableException.class,
                () -> strategy.findRoute(p(2, 2.4), p(2, 9), WATER, List.of(REEF, strait)));
    }

    @Test
    void aDestinationInsideAZoneIsStillNoRoute() {
        assertThrows(NoRouteAvailableException.class,
                () -> strategy.findRoute(p(2, 2.4), p(2, 2.0), WATER, List.of(REEF)));
    }

    @Test
    void aStartOnLandIsNoRoute() {
        RouteStrategy next = mock(RouteStrategy.class);

        assertThrows(NoRouteAvailableException.class,
                () -> new ExitRouteStrategy(new RouteGraphBuilder(), next).findRoute(p(3, 5), null, WATER, List.of(REEF)));
        verify(next, never()).findRoute(any(), any(), any(), any());
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> strategy.findRoute(null, p(2, 9), WATER, List.of()));
        assertThrows(NullPointerException.class, () -> new ExitRouteStrategy(null, new VisibilityGraphRouteStrategy()));
        assertThrows(NullPointerException.class, () -> new ExitRouteStrategy(new RouteGraphBuilder(), null));
    }
}
