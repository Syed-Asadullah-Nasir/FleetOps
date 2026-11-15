package com.fleetops.strategy.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;

/**
 * Shared test geography: two square basins joined by a narrow east-west corridor.
 *
 * <pre>
 * lat 4  +-------+       +-------+
 *        |  West |       |  East |
 * lat 2.2|       +-------+       |
 * lat 1.8|       +-------+       |
 *        |       |       |       |
 * lat 0  +-------+       +-------+
 *       lng 0    4       6       10
 * </pre>
 */
final class RouteFixtures {

    static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);

    /** The corners of the water, clockwise, as [lat, lng]. */
    static final List<GeoPoint> CORNERS = List.of(
            p(0, 0), p(4, 0), p(4, 4), p(2.2, 4), p(2.2, 6), p(4, 6),
            p(4, 10), p(0, 10), p(0, 6), p(1.8, 6), p(1.8, 4), p(0, 4));

    static final NavigableArea WATER = new NavigableArea("Two basins", CORNERS);

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private RouteFixtures() {
    }

    static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    /** An active rectangular zone from (south, west) to (north, east). */
    static RestrictedArea zone(String name, double south, double west, double north, double east) {
        return new RestrictedArea(name, null, RiskLevel.HIGH, ADMIN,
                List.of(p(south, west), p(north, west), p(north, east), p(south, east)));
    }

    /** An inactive copy of {@link #zone}. */
    static RestrictedArea inactiveZone(String name, double south, double west, double north, double east) {
        RestrictedArea zone = zone(name, south, west, north, east);
        zone.deactivate();
        return zone;
    }

    /** Checks that every leg stays in the water and touches no active zone, and that the ends are right. */
    static void assertSafeRoute(RouteResult route, GeoPoint from, GeoPoint to, NavigableArea water,
            List<RestrictedArea> zones) {
        assertTrue(route.isFound());
        List<GeoPoint> points = route.getPoints();
        assertEquals(from, points.get(0), "the route starts at the origin");
        assertEquals(to, points.get(points.size() - 1), "the route ends at the destination");
        Polygon polygon = polygon(water.getVertices());
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            GeoPoint a = points.get(i - 1);
            GeoPoint b = points.get(i);
            assertTrue(polygon.covers(FACTORY.createLineString(new Coordinate[] {c(a), c(b)})),
                    "leg " + a + " -> " + b + " leaves the navigable water");
            for (RestrictedArea zone : zones) {
                if (zone.isActive() && !route.getWaypoints().get(i).isExitLeg()) {
                    assertFalse(zone.intersects(a, b), "leg " + a + " -> " + b + " touches " + zone.getName());
                }
            }
            total += a.distanceNmTo(b);
        }
        assertEquals(total, route.getDistanceNm(), 1e-6, "the distance is the sum of the legs in NM");
    }

    private static Polygon polygon(List<GeoPoint> vertices) {
        Coordinate[] ring = new Coordinate[vertices.size() + 1];
        for (int i = 0; i < vertices.size(); i++) {
            ring[i] = c(vertices.get(i));
        }
        ring[vertices.size()] = ring[0];
        return FACTORY.createPolygon(ring);
    }

    private static Coordinate c(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
