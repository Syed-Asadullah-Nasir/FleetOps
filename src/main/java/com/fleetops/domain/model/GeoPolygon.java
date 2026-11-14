package com.fleetops.domain.model;

import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;

/**
 * A polygon on the map that can answer geometry questions without a database.
 *
 * <p>It is used by restricted areas and the navigable water. The corners are
 * {@link GeoPoint}s; the polygon is treated as flat, which is accurate enough for
 * a region the size of the Gulf. A point on the edge counts as inside.
 */
public final class GeoPolygon {

    /** Smallest number of different corners a polygon needs. */
    public static final int MIN_VERTICES = 3;

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private final List<GeoPoint> vertices;
    /** The corners without a repeated closing point. */
    private final List<GeoPoint> ring;
    private final PreparedGeometry prepared;

    /**
     * Creates a polygon from its corners. The polygon is closed automatically, so the first
     * corner does not have to be repeated at the end (if it is, the repeat is ignored).
     *
     * @param corners the corners in order, at least {@value #MIN_VERTICES} different points
     * @throws IllegalArgumentException if there are fewer than {@value #MIN_VERTICES} corners
     * @throws NullPointerException if the list or a corner is {@code null}
     */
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

    /**
     * Returns the corners as they were given.
     *
     * @return an unmodifiable list of the corners
     */
    public List<GeoPoint> getVertices() {
        return vertices;
    }

    /**
     * Tells whether a point lies inside the polygon or on its edge.
     *
     * @param point the point to test
     * @return {@code true} if the point is inside or on the edge
     */
    public boolean contains(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return prepared.covers(FACTORY.createPoint(toCoordinate(point)));
    }

    /**
     * Tells whether the straight line between two points touches the polygon, that is,
     * whether it crosses the edge, lies inside, or touches the edge.
     *
     * @param from start of the line
     * @param to end of the line
     * @return {@code true} if the line and the polygon have at least one point in common
     */
    public boolean intersects(GeoPoint from, GeoPoint to) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (from.equals(to)) {
            return contains(from);
        }
        Coordinate[] line = {toCoordinate(from), toCoordinate(to)};
        return prepared.intersects(FACTORY.createLineString(line));
    }

    /**
     * Calculates how far a point lies outside the polygon, for example how far a port lies outside
     * the navigable water (FR-14). The distance is measured to the nearest edge on a flat map that
     * is true to scale near the point, which is accurate for the short distances such a check uses.
     *
     * @param point the point to measure
     * @return {@code 0} if the point is inside or on the edge, otherwise the distance to the nearest
     *         edge in nautical miles
     */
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

    /** Distance from (0, 0) to the segment from (ax, ay) to (bx, by). */
    private static double distanceFromOrigin(double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / lengthSquared));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    // JTS uses x for east-west and y for north-south, so longitude is x and latitude is y.
    private static Coordinate toCoordinate(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
