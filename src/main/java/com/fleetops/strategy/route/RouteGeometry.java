package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.locationtech.jts.densify.Densifier;
import org.locationtech.jts.geom.util.GeometryFixer;
import org.locationtech.jts.operation.buffer.BufferOp;
import org.locationtech.jts.operation.buffer.BufferParameters;
import org.locationtech.jts.operation.distance.DistanceOp;
import org.locationtech.jts.operation.union.UnaryUnionOp;

/**
 * The geometry a route is checked against: the navigable water and the region blocked by the active
 * restricted areas (FR-25, FR-72).
 *
 * <p>Overlapping restricted areas are merged into one blocked region, and parts of an area outside the
 * navigable water simply never matter, because a route must stay inside the water anyway (FR-72).
 * Around the blocked region lies a thin margin; its corners are the graph nodes next to the areas, so a
 * route passes an area at a small distance instead of touching its edge.
 *
 * <p>All checks work on a flat map with longitude as x and latitude as y, like the rest of the geometry
 * code; distances are measured in nautical miles on the sphere.
 */
final class RouteGeometry {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    /** Mitre joins keep the corners of the margin sharp, so it has about as many corners as the areas. */
    private static final double MITRE_LIMIT = 5.0;

    private final List<RestrictedArea> zones;
    private final Polygon water;
    private final PreparedGeometry preparedWater;
    private final PreparedGeometry preparedBlocked;
    private final Geometry margin;

    /**
     * Builds the geometry.
     *
     * @param area the navigable water
     * @param zones the restricted areas; inactive ones are ignored (FR-19)
     * @param marginDeg the width of the margin around the blocked region in degrees, at least 0
     */
    RouteGeometry(NavigableArea area, List<RestrictedArea> zones, double marginDeg) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(zones, "zones");
        this.zones = zones.stream().filter(Objects::nonNull).filter(RestrictedArea::isActive).toList();
        this.water = polygon(area.getVertices());
        this.preparedWater = PreparedGeometryFactory.prepare(water);
        if (this.zones.isEmpty()) {
            this.preparedBlocked = null;
            this.margin = FACTORY.createPolygon();
        } else {
            List<Geometry> parts = new ArrayList<>();
            for (RestrictedArea zone : this.zones) {
                parts.add(GeometryFixer.fix(polygon(zone.getVertices())));
            }
            Geometry blocked = UnaryUnionOp.union(parts);
            this.preparedBlocked = PreparedGeometryFactory.prepare(blocked);
            BufferParameters parameters = new BufferParameters();
            parameters.setJoinStyle(BufferParameters.JOIN_MITRE);
            parameters.setMitreLimit(MITRE_LIMIT);
            this.margin = BufferOp.bufferOp(blocked, marginDeg, parameters);
        }
    }

    /**
     * Tells whether a point lies in the navigable water or on its edge.
     *
     * @param point the point
     * @return {@code true} if the point is in the water
     */
    boolean inWater(GeoPoint point) {
        return preparedWater.covers(FACTORY.createPoint(coordinate(point)));
    }

    /**
     * Tells whether a point lies inside an active restricted area or on its edge.
     *
     * @param point the point
     * @return {@code true} if the point is blocked
     */
    boolean isBlocked(GeoPoint point) {
        return preparedBlocked != null && preparedBlocked.intersects(FACTORY.createPoint(coordinate(point)));
    }

    /**
     * Returns the names of the active restricted areas that contain a point, for messages (FR-69).
     *
     * @param point the point
     * @return the names, possibly empty
     */
    List<String> zoneNamesAt(GeoPoint point) {
        return zones.stream().filter(z -> z.contains(point)).map(RestrictedArea::getName).toList();
    }

    /**
     * Tells whether a ship can sail straight from one point to another: the line stays in the navigable
     * water and does not touch any active restricted area.
     *
     * @param from the start of the line
     * @param to the end of the line
     * @return {@code true} if the line is clear
     */
    boolean isClear(GeoPoint from, GeoPoint to) {
        if (from.equals(to)) {
            return inWater(from) && !isBlocked(from);
        }
        Geometry line = FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)});
        return preparedWater.covers(line) && (preparedBlocked == null || !preparedBlocked.intersects(line));
    }

    /**
     * Tells whether a straight line stays in the navigable water, ignoring restricted areas. Used for
     * the exit leg, which by definition starts inside an area (FR-68).
     *
     * @param from the start of the line
     * @param to the end of the line
     * @return {@code true} if the line stays in the water
     */
    boolean staysInWater(GeoPoint from, GeoPoint to) {
        if (from.equals(to)) {
            return inWater(from);
        }
        return preparedWater.covers(FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)}));
    }

    /**
     * Returns the possible bends of a shortest route: the corners of the navigable water and the corners
     * of the margin around the blocked region that lie in the water and outside every active area.
     *
     * @return the nodes without duplicates
     */
    List<GeoPoint> nodes() {
        Set<GeoPoint> nodes = new LinkedHashSet<>();
        addUsable(water.getCoordinates(), nodes);
        addUsable(margin.getCoordinates(), nodes);
        return new ArrayList<>(nodes);
    }

    /**
     * Returns how far a straight leg sails inside the blocked region.
     *
     * @param from the start of the leg
     * @param to the end of the leg
     * @return the distance inside the active restricted areas in nautical miles, between 0 and the leg's length
     */
    double insideNm(GeoPoint from, GeoPoint to) {
        if (preparedBlocked == null || from.equals(to)) {
            return 0.0;
        }
        Geometry leg = FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)});
        if (!preparedBlocked.intersects(leg)) {
            return 0.0;
        }
        double share = preparedBlocked.getGeometry().intersection(leg).getLength() / leg.getLength();
        return Math.min(1.0, share) * from.distanceNmTo(to);
    }

    /** Spacing of the points tried along the edge of the blocked region, in degrees (about 1.2 NM). */
    private static final double RIM_SPACING_DEG = 0.02;

    /**
     * Returns the place where a vessel inside the blocked region leaves it with the least distance inside
     * the areas (FR-68, exit and hold): a point just outside every active area, on the margin around the
     * blocked region, in any direction, that the vessel can sail to in a straight line without leaving the
     * navigable water. The points tried are the nearest point and the corners of every piece of the margin
     * edge and points along it every {@value #RIM_SPACING_DEG} degrees, so the point where a straight line
     * first leaves the region is among them even when the nearest point of the edge lies behind land. Among
     * them the one with the fewest nautical miles inside the areas wins, then the shortest leg.
     *
     * @param point a point inside the blocked region
     * @return the exit point, or {@code null} if there is no safe water the vessel can sail to
     */
    GeoPoint bestExitPoint(GeoPoint point) {
        Geometry rim = margin.getBoundary().intersection(water);
        if (rim.isEmpty()) {
            return null;
        }
        Set<GeoPoint> candidates = new LinkedHashSet<>(exitCandidates(point));
        addUsable(Densifier.densify(rim, RIM_SPACING_DEG).getCoordinates(), candidates);
        GeoPoint best = null;
        double bestInside = Double.MAX_VALUE;
        double bestLength = Double.MAX_VALUE;
        for (GeoPoint candidate : candidates) {
            if (!staysInWater(point, candidate)) {
                continue;
            }
            double inside = Math.round(insideNm(point, candidate) * 10) / 10.0;
            double length = point.distanceNmTo(candidate);
            if (inside < bestInside || (inside == bestInside && length < bestLength)) {
                best = candidate;
                bestInside = inside;
                bestLength = length;
            }
        }
        return best;
    }

    /**
     * Returns the bends a route of the least exposure can have: the nodes of the shortest-route graph and
     * the corners of the blocked region itself, because a route that has to cross an area bends at its
     * corners to sail the least distance inside it.
     *
     * @return the nodes in the water, without duplicates
     */
    List<GeoPoint> exposureNodes() {
        Set<GeoPoint> nodes = new LinkedHashSet<>(nodes());
        if (preparedBlocked != null) {
            for (Coordinate c : preparedBlocked.getGeometry().getCoordinates()) {
                if (c.y >= -90 && c.y <= 90 && c.x >= -180 && c.x <= 180 && inWater(new GeoPoint(c.y, c.x))) {
                    nodes.add(new GeoPoint(c.y, c.x));
                }
            }
        }
        return new ArrayList<>(nodes);
    }

    /**
     * Returns places just outside the blocked region where an exit leg could end (FR-68), nearest first.
     * The edge of the margin inside the water may fall into several pieces (for example one in each
     * basin); the candidates are the nearest point of each piece and the corners of every piece.
     *
     * @param point a point inside the blocked region
     * @return the candidates in the water and outside every active area, nearest first; empty if the
     *         blocked region leaves no water free
     */
    List<GeoPoint> exitCandidates(GeoPoint point) {
        Geometry rim = margin.getBoundary().intersection(water);
        Geometry origin = FACTORY.createPoint(coordinate(point));
        Set<GeoPoint> candidates = new LinkedHashSet<>();
        for (int i = 0; i < rim.getNumGeometries(); i++) {
            Geometry piece = rim.getGeometryN(i);
            if (!piece.isEmpty()) {
                addUsable(new Coordinate[] {DistanceOp.nearestPoints(piece, origin)[0]}, candidates);
                addUsable(piece.getCoordinates(), candidates);
            }
        }
        List<GeoPoint> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble(point::distanceNmTo));
        return sorted;
    }

    /**
     * Returns one way out of the blocked region for each piece of its edge inside the water: the nearest
     * point of that piece, if the ship can sail to it in a straight line. A zone across a strait has a piece
     * on each side, so a route can leave towards either side, not only the nearest one.
     *
     * @param point a point inside the blocked region
     * @return the points, nearest first; empty if there is no safe water to sail to
     */
    List<GeoPoint> exitPoints(GeoPoint point) {
        Geometry rim = margin.getBoundary().intersection(water);
        Geometry origin = FACTORY.createPoint(coordinate(point));
        Set<GeoPoint> nearest = new LinkedHashSet<>();
        for (int i = 0; i < rim.getNumGeometries(); i++) {
            Geometry piece = rim.getGeometryN(i);
            if (!piece.isEmpty()) {
                addUsable(new Coordinate[] {DistanceOp.nearestPoints(piece, origin)[0]}, nearest);
            }
        }
        List<GeoPoint> reachable = new ArrayList<>(nearest.stream().filter(p -> staysInWater(point, p)).toList());
        GeoPoint best = bestExitPoint(point);
        if (best != null && !reachable.contains(best)) {
            reachable.add(best);
        }
        reachable.sort(Comparator.comparingDouble(point::distanceNmTo));
        return reachable;
    }

    private void addUsable(Coordinate[] coordinates, Set<GeoPoint> target) {
        for (Coordinate c : coordinates) {
            if (c.y < -90 || c.y > 90 || c.x < -180 || c.x > 180) {
                continue;
            }
            GeoPoint point = new GeoPoint(c.y, c.x);
            if (inWater(point) && !isBlocked(point)) {
                target.add(point);
            }
        }
    }

    private static Polygon polygon(List<GeoPoint> vertices) {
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
