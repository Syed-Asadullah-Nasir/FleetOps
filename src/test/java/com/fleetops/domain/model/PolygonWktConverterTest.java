package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PolygonWktConverterTest {

    private final PolygonWktConverter converter = new PolygonWktConverter();

    private static final List<GeoPoint> TRIANGLE =
            List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56));

    @Test
    void writesLongitudeFirstAndClosesTheRing() {
        assertEquals("POLYGON ((55 25, 56 25, 56 26, 55 25))", converter.convertToDatabaseColumn(TRIANGLE));
    }

    @Test
    void readsBackTheSameCornersWithoutTheClosingPoint() {
        String wkt = converter.convertToDatabaseColumn(TRIANGLE);

        assertEquals(TRIANGLE, converter.convertToEntityAttribute(wkt));
    }

    @Test
    void keepsDecimalPrecision() {
        List<GeoPoint> precise = List.of(new GeoPoint(25.123456, 55.654321), new GeoPoint(25.5, 56.25),
                new GeoPoint(26.000001, 56.999999));

        assertEquals(precise, converter.convertToEntityAttribute(converter.convertToDatabaseColumn(precise)));
    }

    @Test
    void anAlreadyClosedRingIsNotClosedTwice() {
        List<GeoPoint> closed = List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56),
                new GeoPoint(25, 55));

        assertEquals("POLYGON ((55 25, 56 25, 56 26, 55 25))", converter.convertToDatabaseColumn(closed));
    }

    @Test
    void nullStaysNullAndEmptyBecomesAnEmptyPolygon() {
        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
        assertEquals("POLYGON EMPTY", converter.convertToDatabaseColumn(List.of()));
        assertTrue(converter.convertToEntityAttribute("POLYGON EMPTY").isEmpty());
    }

    @Test
    void rejectsTextThatIsNotAPolygon() {
        assertThrows(IllegalArgumentException.class, () -> converter.convertToEntityAttribute("not wkt"));
        assertThrows(IllegalArgumentException.class, () -> converter.convertToEntityAttribute("POINT (55 25)"));
    }

    @Test
    void longInvalidTextIsShortenedInTheMessage() {
        String junk = "x".repeat(200);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> converter.convertToEntityAttribute(junk));

        assertTrue(e.getMessage().endsWith("..."), e.getMessage());
    }
}
