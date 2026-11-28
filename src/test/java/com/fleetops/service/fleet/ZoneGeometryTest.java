package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Overlap and union of restricted areas for the merge rule. */
@Tag("unit")
class ZoneGeometryTest {

    static List<GeoPoint> box(double south, double west, double north, double east) {
        return List.of(new GeoPoint(south, west), new GeoPoint(south, east), new GeoPoint(north, east),
                new GeoPoint(north, west));
    }

    @Test
    void overlappingRectanglesOverlapAndTheirUnionHasTheUnionArea() {
        List<GeoPoint> a = box(25, 55, 26, 56);
        List<GeoPoint> b = box(25.5, 55.5, 26.5, 56.5);

        assertTrue(ZoneGeometry.overlaps(a, b));
        List<GeoPoint> union = ZoneGeometry.union(List.of(a, b)).orElseThrow();
        assertEquals(1 + 1 - 0.25, ZoneGeometry.area(union), 1e-9);
        assertEquals(8, union.size(), "an L-shaped outline of eight corners");
    }

    @Test
    void areasThatOnlyTouchDoNotOverlap() {
        List<GeoPoint> a = box(25, 55, 26, 56);

        assertFalse(ZoneGeometry.overlaps(a, box(25, 56, 26, 57)), "a shared edge");
        assertFalse(ZoneGeometry.overlaps(a, box(26, 56, 27, 57)), "a shared corner");
        assertFalse(ZoneGeometry.overlaps(a, box(27, 58, 28, 59)), "apart");
    }

    @Test
    void anAreaInsideAnotherOverlapsIt() {
        assertTrue(ZoneGeometry.overlaps(box(25, 55, 26, 56), box(25.2, 55.2, 25.4, 55.4)));
        assertEquals(1.0, ZoneGeometry.area(ZoneGeometry.union(List.of(box(25, 55, 26, 56), box(25.2, 55.2, 25.4, 55.4)))
                .orElseThrow()), 1e-9);
    }

    @Test
    void aUnionInSeveralPiecesOrWithAHoleIsNotOneArea() {
        assertTrue(ZoneGeometry.union(List.of(box(25, 55, 26, 56), box(27, 57, 28, 58))).isEmpty(), "two pieces");
        // Four bars around a gap: one outline with a hole.
        List<List<GeoPoint>> ring = List.of(box(25, 55, 25.2, 56), box(25.8, 55, 26, 56), box(25, 55, 26, 55.2),
                box(25, 55.8, 26, 56));
        assertTrue(ZoneGeometry.union(ring).isEmpty(), "a hole");
    }

    @Test
    void aRepeatedFirstCornerIsAccepted() {
        List<GeoPoint> closed = List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56),
                new GeoPoint(25, 55));

        assertEquals(0.5, ZoneGeometry.area(closed), 1e-9);
    }
}
