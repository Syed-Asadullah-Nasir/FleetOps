package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Point in polygon and click hit-testing (FR-22, FR-55). */
@Tag("unit")
class MapHitTesterTest {

    /** A U shape open to the north: the middle (26.5, 55) is outside. */
    private static final List<GeoPoint> U_SHAPE = List.of(new GeoPoint(25, 54), new GeoPoint(25, 56),
            new GeoPoint(28, 56), new GeoPoint(28, 55.5), new GeoPoint(26, 55.5), new GeoPoint(26, 54.5),
            new GeoPoint(28, 54.5), new GeoPoint(28, 54));

    private record Item(String name, GeoPoint at) {
    }

    private record Zone(String name, List<GeoPoint> corners) {
    }

    private MapViewport viewport;

    @BeforeEach
    void setUp() {
        viewport = new MapViewport();
        viewport.setSize(1000, 1000);
        viewport.fitTo(new MapViewport.Bounds(24, 53, 29, 58), 0);
    }

    @Test
    void pointsInsideAConcavePolygon() {
        assertTrue(MapHitTester.contains(U_SHAPE, new GeoPoint(25.5, 55)));
        assertTrue(MapHitTester.contains(U_SHAPE, new GeoPoint(27, 54.2)));
        assertTrue(MapHitTester.contains(U_SHAPE, new GeoPoint(27, 55.8)));
    }

    @Test
    void pointsOutsideAConcavePolygon() {
        assertFalse(MapHitTester.contains(U_SHAPE, new GeoPoint(27, 55)), "inside the notch");
        assertFalse(MapHitTester.contains(U_SHAPE, new GeoPoint(24, 55)));
        assertFalse(MapHitTester.contains(U_SHAPE, new GeoPoint(26.5, 57)));
    }

    @Test
    void closedPolygonGivesTheSameAnswer() {
        List<GeoPoint> closed = new java.util.ArrayList<>(U_SHAPE);
        closed.add(U_SHAPE.get(0));
        assertTrue(MapHitTester.contains(closed, new GeoPoint(25.5, 55)));
        assertFalse(MapHitTester.contains(closed, new GeoPoint(27, 55)));
    }

    @Test
    void lessThanThreeCornersContainNothing() {
        assertFalse(MapHitTester.contains(List.of(new GeoPoint(25, 54), new GeoPoint(26, 55)), new GeoPoint(25.5, 54.5)));
    }

    @Test
    void nearestItemWithinTheTolerance() {
        Item a = new Item("a", new GeoPoint(26, 55));
        Item b = new Item("b", new GeoPoint(26, 55.05));
        double x = viewport.screenX(55.04);
        double y = viewport.screenY(26);

        Item hit = MapHitTester.nearest(List.of(a, b), Item::at, viewport, x, y, 12);

        assertEquals("b", hit.name());
    }

    @Test
    void clickFartherThanTheToleranceHitsNothing() {
        Item a = new Item("a", new GeoPoint(26, 55));
        double x = viewport.screenX(55) + 13;
        double y = viewport.screenY(26);

        assertNull(MapHitTester.nearest(List.of(a), Item::at, viewport, x, y, 12));
        assertEquals(a, MapHitTester.nearest(List.of(a), Item::at, viewport, x - 2, y, 12));
        assertNull(MapHitTester.nearest(List.<Item>of(), Item::at, viewport, x, y, 12));
    }

    @Test
    void onATieTheItemDrawnOnTopWins() {
        Item first = new Item("first", new GeoPoint(26, 55));
        Item second = new Item("second", new GeoPoint(26, 55));
        Item hit = MapHitTester.nearest(List.of(first, second), Item::at, viewport, viewport.screenX(55),
                viewport.screenY(26), 5);
        assertEquals("second", hit.name());
    }

    @Test
    void topmostZoneUnderThePoint() {
        Zone big = new Zone("big", List.of(new GeoPoint(25, 54), new GeoPoint(25, 57), new GeoPoint(28, 57),
                new GeoPoint(28, 54)));
        Zone small = new Zone("small", List.of(new GeoPoint(26, 55), new GeoPoint(26, 56), new GeoPoint(27, 56),
                new GeoPoint(27, 55)));
        Function<Zone, List<GeoPoint>> corners = Zone::corners;

        assertEquals("small", MapHitTester.topmostContaining(List.of(big, small), corners, new GeoPoint(26.5, 55.5)).name());
        assertEquals("big", MapHitTester.topmostContaining(List.of(big, small), corners, new GeoPoint(25.5, 54.5)).name());
        assertNull(MapHitTester.topmostContaining(List.of(big, small), corners, new GeoPoint(29, 54.5)));
    }
}
