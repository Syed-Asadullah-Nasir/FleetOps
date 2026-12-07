package com.fleetops.domain.model;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKTReader;
import org.locationtech.jts.io.WKTWriter;

/** Stores a list of polygon corners as WKT text, for example POLYGON ((55 25, 56 25, 56 26, 55 25)). */
@Converter
public class PolygonWktConverter implements AttributeConverter<List<GeoPoint>, String> {

    private static final GeometryFactory FACTORY = new GeometryFactory();

    /** Creates the converter. */
    public PolygonWktConverter() {}

    @Override
    public String convertToDatabaseColumn(List<GeoPoint> corners) {
        if (corners == null) {
            return null;
        }
        if (corners.isEmpty()) {
            return FACTORY.createPolygon().toText();
        }
        List<Coordinate> ring = new ArrayList<>();
        for (GeoPoint p : corners) {
            ring.add(new Coordinate(p.getLng(), p.getLat()));
        }
        if (!ring.get(0).equals2D(ring.get(ring.size() - 1))) {
            ring.add(new Coordinate(ring.get(0)));
        }
        LinearRing shell = FACTORY.createLinearRing(ring.toArray(new Coordinate[0]));
        return new WKTWriter().write(FACTORY.createPolygon(shell));
    }

    @Override
    public List<GeoPoint> convertToEntityAttribute(String wkt) {
        if (wkt == null) {
            return null;
        }
        Geometry geometry;
        try {
            geometry = new WKTReader(FACTORY).read(wkt);
        } catch (ParseException e) {
            throw new IllegalArgumentException("Stored polygon is not valid WKT: " + abbreviate(wkt), e);
        }
        if (!(geometry instanceof Polygon polygon)) {
            throw new IllegalArgumentException("Stored shape is not a polygon: " + geometry.getGeometryType());
        }
        List<GeoPoint> corners = new ArrayList<>();
        if (polygon.isEmpty()) {
            return corners;
        }
        Coordinate[] ring = polygon.getExteriorRing().getCoordinates();
        for (int i = 0; i < ring.length - 1; i++) {
            corners.add(new GeoPoint(ring[i].getY(), ring[i].getX()));
        }
        return corners;
    }

    private static String abbreviate(String text) {
        return text.length() <= 60 ? text : text.substring(0, 60) + "...";
    }
}
