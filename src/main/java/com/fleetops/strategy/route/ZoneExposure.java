package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.union.UnaryUnionOp;

/**
 * Measures how far a route runs inside active restricted areas, in nautical miles. Diversion options for
 * a vessel inside an area are ranked by this distance.
 *
 * <p>Overlapping areas are merged first, so a stretch inside two areas counts only once. Inactive areas
 * are ignored (FR-19). The areas are measured as drawn, without the safety margin the route graph keeps
 * around them.
 *
 * <p>Each leg is intersected with the areas on a flat map, with longitude as x and latitude as y, like
 * the rest of the geometry code; the share of the leg that lies inside is applied to the leg's
 * great-circle length (NFR-25).
 */
public final class ZoneExposure {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private ZoneExposure() {
    }

    /**
     * Returns the distance a route sails inside the active restricted areas.
     *
     * @param route the route; a route that was not found has no legs and gives 0
     * @param zones the restricted areas; only active ones are used
     * @return the distance inside the areas in nautical miles, between 0 and the route's distance
     * @throws NullPointerException if an argument is {@code null}
     */
    public static double insideNm(RouteResult route, List<RestrictedArea> zones) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(zones, "zones");
        List<GeoPoint> points = route.getPoints();
        List<Geometry> parts = new ArrayList<>();
        for (RestrictedArea zone : zones) {
            if (zone != null && zone.isActive()) {
                parts.add(GeometryFixer.fix(polygon(zone.getVertices())));
            }
        }
        if (parts.isEmpty() || points.size() < 2) {
            return 0.0;
        }
        PreparedGeometry blocked = PreparedGeometryFactory.prepare(UnaryUnionOp.union(parts));
        double inside = 0.0;
        for (int i = 1; i < points.size(); i++) {
            inside += legInsideNm(blocked, points.get(i - 1), points.get(i));
        }
        return Math.min(inside, route.getDistanceNm());
    }

    /**
     * Returns the distance a route sails inside the active restricted areas after its exit leg (FR-68). The
     * exit leg out of an area is allowed; anything inside an area after it means the route enters an area,
     * which only an override may allow (FR-29, FR-69).
     *
     * @param route the route; its exit leg is the run of waypoints marked at its start
     * @param zones the restricted areas; only active ones are used
     * @return the distance inside the areas after the exit leg in nautical miles; for a route without an
     *         exit leg, the same as {@link #insideNm(RouteResult, List)}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static double insideNmAfterExitLeg(RouteResult route, List<RestrictedArea> zones) {
        Objects.requireNonNull(route, "route");
        int exitLegPoints = (int) route.getWaypoints().stream().takeWhile(w -> w.isExitLeg()).count();
        if (exitLegPoints == 0) {
            return insideNm(route, zones);
        }
        List<GeoPoint> points = route.getPoints();
        return insideNm(RouteResult.of(points.subList(exitLegPoints - 1, points.size()), 0), zones);
    }

    /** The great-circle length of a leg times the share of it that lies inside the blocked region. */
    private static double legInsideNm(PreparedGeometry blocked, GeoPoint from, GeoPoint to) {
        if (from.equals(to)) {
            return 0.0;
        }
        LineString leg = FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)});
        if (!blocked.intersects(leg)) {
            return 0.0;
        }
        double share = blocked.getGeometry().intersection(leg).getLength() / leg.getLength();
        return Math.min(1.0, share) * from.distanceNmTo(to);
    }

    private static Geometry polygon(List<GeoPoint> vertices) {
        int count = vertices.size();
        boolean closed = count > 1 && vertices.get(0).equals(vertices.get(count - 1));
        int distinct = closed ? count - 1 : count;
        if (distinct < 3) {
            throw new IllegalArgumentException("A polygon needs at least 3 points but got " + distinct);
        }
        Coordinate[] ring = new Coordinate[distinct + 1];
        for (int i = 0; i < distinct; i++) {
            ring[i] = coordinate(vertices.get(i));
        }
        ring[distinct] = new Coordinate(ring[0]);
        return FACTORY.createPolygon(ring);
    }

    // JTS uses x for east-west and y for north-south, so longitude is x and latitude is y.
    private static Coordinate coordinate(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
