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

/** Measures how far a route runs inside active restricted areas, in nautical miles. */
public final class ZoneExposure {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private ZoneExposure() {
    }

    /** Returns the distance a route sails inside the active restricted areas. */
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

    /** Returns the distance a route sails inside the active restricted areas after its exit leg (FR-68). */
    public static double insideNmAfterExitLeg(RouteResult route, List<RestrictedArea> zones) {
        Objects.requireNonNull(route, "route");
        int exitLegPoints = (int) route.getWaypoints().stream().takeWhile(w -> w.isExitLeg()).count();
        if (exitLegPoints == 0) {
            return insideNm(route, zones);
        }
        List<GeoPoint> points = route.getPoints();
        return insideNm(RouteResult.of(points.subList(exitLegPoints - 1, points.size()), 0), zones);
    }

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

    // JTS uses x = longitude and y = latitude.
    private static Coordinate coordinate(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
