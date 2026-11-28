package com.fleetops.strategy.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Waypoint;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RouteResultTest {

    private static final GeoPoint A = new GeoPoint(25, 55);
    private static final GeoPoint B = new GeoPoint(25, 56);
    private static final GeoPoint C = new GeoPoint(26, 56);

    @Test
    void ofNumbersTheWaypointsAndAddsUpTheDistance() {
        RouteResult route = RouteResult.of(List.of(A, B, C), 0);

        assertTrue(route.isFound());
        assertEquals(List.of(A, B, C), route.getPoints());
        assertEquals(List.of(0, 1, 2), route.getWaypoints().stream().map(Waypoint::getSeq).toList());
        assertTrue(route.getWaypoints().stream().noneMatch(Waypoint::isExitLeg));
        assertEquals(A.distanceNmTo(B) + B.distanceNmTo(C), route.getDistanceNm(), 1e-9);
        assertTrue(route.getMessage().contains("3 waypoints"), route.getMessage());
    }

    @Test
    void theFirstPointsCanBeMarkedAsExitLeg() {
        RouteResult route = RouteResult.of(List.of(A, B, C), 2);

        assertEquals(List.of(true, true, false), route.getWaypoints().stream().map(Waypoint::isExitLeg).toList());
    }

    @Test
    void aSinglePointIsARouteOfLengthZero() {
        RouteResult route = RouteResult.of(List.of(A), 0);

        assertTrue(route.isFound());
        assertEquals(0, route.getDistanceNm());
        assertEquals(List.of(A), route.getPoints());
    }

    @Test
    void invalidInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> RouteResult.of(List.of(), 0));
        assertThrows(IllegalArgumentException.class, () -> RouteResult.of(List.of(A, B), 1));
        assertThrows(IllegalArgumentException.class, () -> RouteResult.of(List.of(A, B), 3));
        assertThrows(IllegalArgumentException.class, () -> RouteResult.of(List.of(A, B), -1));
    }

    @Test
    void theWaypointsCannotBeChanged() {
        RouteResult route = RouteResult.of(List.of(A, B), 0);

        assertThrows(UnsupportedOperationException.class, () -> route.getWaypoints().clear());
    }

    @Test
    void notFoundHasNoWaypointsAndKeepsTheMessage() {
        RouteResult none = RouteResult.notFound("The strait is blocked.");

        assertFalse(none.isFound());
        assertTrue(none.getWaypoints().isEmpty());
        assertEquals(0, none.getDistanceNm());
        assertEquals("The strait is blocked.", none.getMessage());
    }
}
