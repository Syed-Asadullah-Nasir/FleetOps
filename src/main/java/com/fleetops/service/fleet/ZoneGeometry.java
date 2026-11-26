package com.fleetops.service.fleet;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.operation.union.UnaryUnionOp;

/**
 * The geometry of the overlap rule for restricted areas (approved extension "Merge overlapping zones", changes FR-72):
 * whether two areas overlap, and the union of overlapping areas as one polygon. Pure, with JTS (x = longitude,
 * y = latitude, as in the routing geometry), unit-tested.
 */
public final class ZoneGeometry {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private ZoneGeometry() {
    }

    /**
     * Tells whether two areas overlap: they share an area of their own (their insides meet). Areas that only touch
     * along an edge or at a corner do not overlap.
     *
     * @param a the corners of one area
     * @param b the corners of the other
     * @return {@code true} if they overlap
     */
    public static boolean overlaps(List<GeoPoint> a, List<GeoPoint> b) {
        Polygon pa = polygon(a);
        Polygon pb = polygon(b);
        return pa.intersects(pb) && !pa.touches(pb);
    }

    /**
     * The union of areas as one area, or empty when it is not a single polygon without holes: areas that do not all
     * hang together give several pieces, and areas around a gap give a hole, which a restricted area (one outline)
     * cannot keep.
     *
     * @param shapes the corners of each area
     * @return the corners of the union, without a repeated first corner, or empty
     */
    public static Optional<List<GeoPoint>> union(List<List<GeoPoint>> shapes) {
        List<Geometry> polygons = new ArrayList<>();
        for (List<GeoPoint> shape : shapes) {
            polygons.add(polygon(shape));
        }
        Geometry union = UnaryUnionOp.union(polygons);
        if (!(union instanceof Polygon result) || result.getNumInteriorRing() > 0 || !result.isValid()) {
            return Optional.empty();
        }
        Coordinate[] ring = result.getExteriorRing().getCoordinates();
        List<GeoPoint> corners = new ArrayList<>();
        for (int i = 0; i < ring.length - 1; i++) {
            corners.add(new GeoPoint(ring[i].y, ring[i].x));
        }
        return Optional.of(corners);
    }

    /**
     * Measures the area of a shape, so the merge can compare shapes.
     *
     * @param shape the corners of an area
     * @return its area in square degrees (for comparing shapes, not for display)
     */
    public static double area(List<GeoPoint> shape) {
        return polygon(shape).getArea();
    }

    private static Polygon polygon(List<GeoPoint> corners) {
        List<Coordinate> ring = new ArrayList<>();
        for (GeoPoint p : corners) {
            ring.add(new Coordinate(p.lng(), p.lat()));
        }
        if (!ring.get(0).equals2D(ring.get(ring.size() - 1))) {
            ring.add(new Coordinate(ring.get(0)));
        }
        return FACTORY.createPolygon(ring.toArray(new Coordinate[0]));
    }
}
