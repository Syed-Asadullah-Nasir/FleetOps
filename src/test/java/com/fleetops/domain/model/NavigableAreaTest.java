package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class NavigableAreaTest {

    private static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    /** A water body shaped like an L: (0,0)-(0,10)-(2,10)-(2,2)-(10,2)-(10,0). */
    private static NavigableArea water() {
        return new NavigableArea("Gulf", List.of(p(0, 0), p(0, 10), p(2, 10), p(2, 2), p(10, 2), p(10, 0)));
    }

    @Test
    void containsPointsInWaterAndRejectsLand() {
        NavigableArea water = water();

        assertTrue(water.contains(p(1, 5)));
        assertTrue(water.contains(p(5, 1)));
        assertFalse(water.contains(p(5, 5)), "inside the L's inner corner, which is land");
        assertFalse(water.contains(p(-1, 5)));
    }

    @Test
    void hasNameAndUpdateTime() {
        NavigableArea water = water();

        assertEquals("Gulf", water.getName());
        assertNotNull(water.getUpdatedAt());
        assertEquals(6, water.getVertices().size());
    }

    @Test
    void setVerticesReplacesTheShape() {
        NavigableArea water = water();

        water.setVertices(List.of(p(50, 50), p(50, 51), p(51, 51)));

        assertFalse(water.contains(p(1, 5)));
        assertTrue(water.contains(p(50.2, 50.8)));
    }

    @Test
    void distanceToTheWaterIsZeroInsideAndGrowsOutside() {
        NavigableArea water = water();

        assertEquals(0.0, water.distanceNmTo(p(1, 5)));
        assertEquals(30.0, water.distanceNmTo(p(2.5, 5)), 0.05);
    }

    @Test
    void needsAtLeastThreePoints() {
        assertThrows(IllegalArgumentException.class, () -> new NavigableArea("Bad", List.of(p(0, 0), p(1, 1))));
        assertThrows(IllegalArgumentException.class, () -> new NavigableArea().contains(p(0, 0)));
    }
}
