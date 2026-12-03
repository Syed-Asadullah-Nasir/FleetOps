package com.fleetops.domain.model;

import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;

/** A polygon on the map that can answer geometry questions without a database. */
public final class GeoPolygon {

    public static final int MIN_VERTICES = 3;

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private final List<GeoPoint> vertices;
    private final List<GeoPoint> ring;
    private final PreparedGeometry prepared;

    /** Creates a polygon from its corners. */
    public GeoPolygon(List<GeoPoint> corners) {
        Objects.requireNonNull(corners, "corners");
        List<GeoPoint> copy = List.copyOf(corners);
        int count = copy.size();
        boolean alreadyClosed = count > 1 && copy.get(0).equals(copy.get(count - 1));
        int distinct = alreadyClosed ? count - 1 : count;
        if (distinct < MIN_VERTICES) {
            throw new IllegalArgumentException(
                    "A polygon needs at least " + MIN_VERTICES + " points but got " + distinct);
        }
        this.vertices = copy;
        this.ring = copy.subList(0, distinct);

        Coordinate[] ring = new Coordinate[distinct + 1];
        for (int i = 0; i < distinct; i++) {
            ring[i] = toCoordinate(copy.get(i));
        }
        ring[distinct] = new Coordinate(ring[0]);
        Polygon polygon = FACTORY.createPolygon(ring);
        this.prepared = PreparedGeometryFactory.prepare(polygon);
    }

    /** Returns the corners as they were given. */
    public List<GeoPoint> getVertices() {
        return vertices;
    }

    /** Tells whether a point lies inside the polygon or on its edge. */
    public boolean contains(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return prepared.covers(FACTORY.createPoint(toCoordinate(point)));
    }

    /** Tells whether the straight line between two points touches the polygon. */
    public boolean intersects(GeoPoint from, GeoPoint to) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (from.equals(to)) {
            return contains(from);
        }
        Coordinate[] line = {toCoordinate(from), toCoordinate(to)};
        return prepared.intersects(FACTORY.createLineString(line));
    }

    /** Calculates how far a point lies outside the polygon (FR-14). */
    public double distanceNmTo(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        if (contains(point)) {
            return 0.0;
        }
        double nmPerDegreeLng = 60.0 * Math.cos(Math.toRadians(point.getLat()));
        double best = Double.MAX_VALUE;
        for (int i = 0; i < ring.size(); i++) {
            GeoPoint a = ring.get(i);
            GeoPoint b = ring.get((i + 1) % ring.size());
            double ax = (a.getLng() - point.getLng()) * nmPerDegreeLng;
            double ay = (a.getLat() - point.getLat()) * 60.0;
            double bx = (b.getLng() - point.getLng()) * nmPerDegreeLng;
            double by = (b.getLat() - point.getLat()) * 60.0;
            best = Math.min(best, distanceFromOrigin(ax, ay, bx, by));
        }
        return best;
    }

    private static double distanceFromOrigin(double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / lengthSquared));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    // JTS uses x = longitude and y = latitude.
    private static Coordinate toCoordinate(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
