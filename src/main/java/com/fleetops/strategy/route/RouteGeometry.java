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

final class RouteGeometry {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private static final double MITRE_LIMIT = 5.0;

    private final List<RestrictedArea> zones;
    private final Polygon water;
    private final PreparedGeometry preparedWater;
    private final PreparedGeometry preparedBlocked;
    private final Geometry margin;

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

    boolean inWater(GeoPoint point) {
        return preparedWater.covers(FACTORY.createPoint(coordinate(point)));
    }

    boolean isBlocked(GeoPoint point) {
        return preparedBlocked != null && preparedBlocked.intersects(FACTORY.createPoint(coordinate(point)));
    }

    List<String> zoneNamesAt(GeoPoint point) {
        return zones.stream().filter(z -> z.contains(point)).map(RestrictedArea::getName).toList();
    }

    boolean isClear(GeoPoint from, GeoPoint to) {
        if (from.equals(to)) {
            return inWater(from) && !isBlocked(from);
        }
        Geometry line = FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)});
        return preparedWater.covers(line) && (preparedBlocked == null || !preparedBlocked.intersects(line));
    }

    boolean staysInWater(GeoPoint from, GeoPoint to) {
        if (from.equals(to)) {
            return inWater(from);
        }
        return preparedWater.covers(FACTORY.createLineString(new Coordinate[] {coordinate(from), coordinate(to)}));
    }

    List<GeoPoint> nodes() {
        Set<GeoPoint> nodes = new LinkedHashSet<>();
        addUsable(water.getCoordinates(), nodes);
        addUsable(margin.getCoordinates(), nodes);
        return new ArrayList<>(nodes);
    }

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

    private static final double RIM_SPACING_DEG = 0.02;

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

    // JTS uses x = longitude and y = latitude.
    private static Coordinate coordinate(GeoPoint point) {
        return new Coordinate(point.getLng(), point.getLat());
    }
}
