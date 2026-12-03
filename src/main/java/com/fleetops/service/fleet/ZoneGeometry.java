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

/** Overlap test and union of restricted areas (changes FR-72). */
public final class ZoneGeometry {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private ZoneGeometry() {
    }

    /** Tells whether two areas overlap: they share an area of their own (their insides meet). */
    public static boolean overlaps(List<GeoPoint> a, List<GeoPoint> b) {
        Polygon pa = polygon(a);
        Polygon pb = polygon(b);
        return pa.intersects(pb) && !pa.touches(pb);
    }

    /** Returns the union of areas, or empty if it is not one polygon without holes. */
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

    /** Measures the area of a shape, so the merge can compare shapes. */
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
