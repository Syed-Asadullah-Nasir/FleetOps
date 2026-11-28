package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class GeoPointTest {

    @Test
    void storesLatitudeThenLongitude() {
        GeoPoint p = new GeoPoint(26.5, 56.25);

        assertEquals(26.5, p.getLat());
        assertEquals(56.25, p.getLng());
        assertEquals("[26.5, 56.25]", p.toString());
    }

    @Test
    void distanceToItselfIsZero() {
        GeoPoint p = new GeoPoint(25.0, 55.0);

        assertEquals(0.0, p.distanceNmTo(p), 1e-9);
    }

    @Test
    void oneDegreeOfLatitudeIsAboutSixtyNauticalMiles() {
        double d = new GeoPoint(0, 0).distanceNmTo(new GeoPoint(1, 0));

        assertEquals(60.04, d, 0.01);
    }

    @Test
    void oneDegreeOfLongitudeAtTheEquatorIsAboutSixtyNauticalMiles() {
        double d = new GeoPoint(0, 10).distanceNmTo(new GeoPoint(0, 11));

        assertEquals(60.04, d, 0.01);
    }

    @Test
    void longitudeDegreesGetShorterAwayFromTheEquator() {
        double d = new GeoPoint(60, 0).distanceNmTo(new GeoPoint(60, 1));

        assertEquals(30.02, d, 0.02);
    }

    @Test
    void knownLongDistanceLondonToNewYork() {
        // London (51.5074, -0.1278) to New York (40.7128, -74.0060) is about 3000 nautical miles.
        double d = new GeoPoint(51.5074, -0.1278).distanceNmTo(new GeoPoint(40.7128, -74.0060));

        assertEquals(3006, d, 15);
    }

    @Test
    void distanceIsSymmetric() {
        GeoPoint a = new GeoPoint(24.5, 54.3);
        GeoPoint b = new GeoPoint(26.9, 56.4);

        assertEquals(a.distanceNmTo(b), b.distanceNmTo(a), 1e-9);
    }

    @Test
    void oppositePointsAreHalfTheEarthApartWithoutNaN() {
        double d = new GeoPoint(0, 0).distanceNmTo(new GeoPoint(0, 180));

        assertEquals(Math.PI * GeoPoint.EARTH_RADIUS_NM, d, 1e-6);
    }

    @Test
    void distanceAcrossTheDateLineIsShort() {
        double d = new GeoPoint(0, 179.5).distanceNmTo(new GeoPoint(0, -179.5));

        assertEquals(60.04, d, 0.01);
    }

    @Test
    void distanceToNullIsRejected() {
        assertThrows(NullPointerException.class, () -> new GeoPoint(0, 0).distanceNmTo(null));
    }

    @Test
    void rejectsLatitudeOutsideRange() {
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(90.01, 0));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(-90.01, 0));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(Double.NaN, 0));
    }

    @Test
    void rejectsLongitudeOutsideRange() {
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(0, 180.01));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(0, -180.01));
        assertThrows(IllegalArgumentException.class, () -> new GeoPoint(0, Double.NaN));
    }

    @Test
    void acceptsTheExtremeValues() {
        new GeoPoint(90, 180);
        new GeoPoint(-90, -180);
    }

    @Test
    void equalsAndHashCodeUseBothCoordinates() {
        GeoPoint a = new GeoPoint(25.0, 55.0);

        assertEquals(a, new GeoPoint(25.0, 55.0));
        assertEquals(a.hashCode(), new GeoPoint(25.0, 55.0).hashCode());
        assertNotEquals(a, new GeoPoint(25.0, 55.1));
        assertNotEquals(a, new GeoPoint(25.1, 55.0));
        assertNotEquals(a, null);
        assertNotEquals(a, "[25.0, 55.0]");
        assertTrue(a.equals(a));
    }
}
