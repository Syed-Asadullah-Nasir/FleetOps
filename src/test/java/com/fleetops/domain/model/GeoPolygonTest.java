package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class GeoPolygonTest {

    private static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    /** A 2 x 2 degree square from (0,0) to (2,2). */
    private static GeoPolygon square() {
        return new GeoPolygon(List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 0)));
    }

    /** A "C" shape: the square from (0,0) to (4,4) without the notch (1..3, 2..4) cut in from the east side. */
    private static GeoPolygon concave() {
        return new GeoPolygon(List.of(
                p(0, 0), p(0, 4), p(1, 4), p(1, 2), p(3, 2), p(3, 4), p(4, 4), p(4, 0)));
    }

    @Test
    void containsPointInside() {
        assertTrue(square().contains(p(1, 1)));
    }

    @Test
    void doesNotContainPointOutside() {
        GeoPolygon sq = square();

        assertFalse(sq.contains(p(3, 1)));
        assertFalse(sq.contains(p(1, -0.001)));
        assertFalse(sq.contains(p(-1, -1)));
    }

    @Test
    void pointOnEdgeOrCornerCountsAsInside() {
        GeoPolygon sq = square();

        assertTrue(sq.contains(p(0, 1)));
        assertTrue(sq.contains(p(2, 2)));
    }

    @Test
    void latitudeAndLongitudeAreNotSwapped() {
        GeoPolygon wide = new GeoPolygon(List.of(p(0, 0), p(0, 10), p(1, 10), p(1, 0)));

        assertTrue(wide.contains(p(0.5, 9)));
        assertFalse(wide.contains(p(9, 0.5)));
    }

    @Test
    void concaveShapeHasAHole() {
        GeoPolygon c = concave();

        assertTrue(c.contains(p(0.5, 3)));
        assertFalse(c.contains(p(2, 3)));
        assertTrue(c.contains(p(2, 1)));
    }

    @Test
    void lineCrossingTheEdgeIntersects() {
        assertTrue(square().intersects(p(1, -1), p(1, 1)));
        assertTrue(square().intersects(p(-1, 1), p(3, 1)));
    }

    @Test
    void lineInsideIntersects() {
        assertTrue(square().intersects(p(0.5, 0.5), p(1.5, 1.5)));
    }

    @Test
    void lineOutsideDoesNotIntersect() {
        GeoPolygon sq = square();

        assertFalse(sq.intersects(p(3, 0), p(3, 3)));
        assertFalse(sq.intersects(p(-1, -1), p(-1, 3)));
    }

    @Test
    void lineTouchingACornerIntersects() {
        assertTrue(square().intersects(p(2, 2), p(3, 3)));
    }

    @Test
    void lineAcrossTheNotchOfAConcaveShapeDoesNotIntersect() {
        // From (2,3) to (2.5,3.5): entirely inside the cut-out, which is not part of the polygon.
        assertFalse(concave().intersects(p(2, 2.5), p(2.5, 3.5)));
    }

    @Test
    void lineAcrossTheNotchEntranceIntersects() {
        assertTrue(concave().intersects(p(2, 1), p(2, 3)));
    }

    @Test
    void zeroLengthLineBehavesLikeAPoint() {
        GeoPolygon sq = square();

        assertTrue(sq.intersects(p(1, 1), p(1, 1)));
        assertFalse(sq.intersects(p(5, 5), p(5, 5)));
    }

    @Test
    void acceptsAClosedRingWithTheFirstPointRepeated() {
        GeoPolygon closed = new GeoPolygon(List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 0), p(0, 0)));

        assertTrue(closed.contains(p(1, 1)));
        assertEquals(5, closed.getVertices().size());
    }

    @Test
    void distanceIsZeroInsideAndOnTheEdge() {
        GeoPolygon sq = square();

        assertEquals(0.0, sq.distanceNmTo(p(1, 1)));
        assertEquals(0.0, sq.distanceNmTo(p(0, 1)));
        assertEquals(0.0, sq.distanceNmTo(p(2, 2)));
    }

    @Test
    void distanceOutsideIsMeasuredToTheNearestEdgeInNauticalMiles() {
        GeoPolygon sq = square();

        // Half a degree of latitude north of the top edge is 30 NM.
        assertEquals(30.0, sq.distanceNmTo(p(2.5, 1)), 0.01);
        // One degree of longitude east of the right edge, near the equator, is about 60 NM.
        assertEquals(60.0, sq.distanceNmTo(p(1, 3)), 0.05);
        // Diagonally off a corner the nearest point is the corner itself.
        assertEquals(Math.hypot(30.0, 30.0), sq.distanceNmTo(p(-0.5, -0.5)), 0.05);
    }

    @Test
    void longitudeDegreesAreShorterFarFromTheEquator() {
        GeoPolygon north = new GeoPolygon(List.of(p(60, 0), p(60, 2), p(62, 2), p(62, 0)));

        // At 61 degrees north one degree of longitude is about 60 * cos(61) = 29 NM.
        assertEquals(60.0 * Math.cos(Math.toRadians(61)), north.distanceNmTo(p(61, 3)), 0.05);
    }

    @Test
    void distanceUsesTheClosingEdgeToo() {
        // The edge from the last corner back to the first is the left edge (longitude 0).
        assertEquals(30.0, square().distanceNmTo(p(1, -0.5)), 0.05);
    }

    @Test
    void distanceRejectsNull() {
        assertThrows(NullPointerException.class, () -> square().distanceNmTo(null));
    }

    @Test
    void needsAtLeastThreePoints() {
        assertThrows(IllegalArgumentException.class, () -> new GeoPolygon(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new GeoPolygon(List.of(p(0, 0), p(1, 1))));
    }

    @Test
    void aClosedRingOfOnlyTwoDifferentPointsIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new GeoPolygon(List.of(p(0, 0), p(1, 1), p(0, 0))));
    }

    @Test
    void rejectsNullInputs() {
        assertThrows(NullPointerException.class, () -> new GeoPolygon(null));
        GeoPolygon sq = square();
        assertThrows(NullPointerException.class, () -> sq.contains(null));
        assertThrows(NullPointerException.class, () -> sq.intersects(null, p(0, 0)));
        assertThrows(NullPointerException.class, () -> sq.intersects(p(0, 0), null));
    }

    @Test
    void verticesAreCopiedAndCannotBeChanged() {
        List<GeoPoint> corners = new ArrayList<>(List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 0)));
        GeoPolygon polygon = new GeoPolygon(corners);

        corners.clear();

        assertEquals(4, polygon.getVertices().size());
        assertThrows(UnsupportedOperationException.class, () -> polygon.getVertices().add(p(1, 1)));
    }
}
