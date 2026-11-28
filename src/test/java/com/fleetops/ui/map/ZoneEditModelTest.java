package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The geometry of editing a restricted area with the mouse. */
@Tag("unit")
class ZoneEditModelTest {

    private static final ZoneEditModel SQUARE = new ZoneEditModel(List.of(new GeoPoint(25, 55), new GeoPoint(25, 56),
            new GeoPoint(26, 56), new GeoPoint(26, 55)));

    @Test
    void movingACornerChangesOnlyThatCorner() {
        ZoneEditModel moved = SQUARE.moveCorner(2, new GeoPoint(26.5, 56.5));

        assertEquals(new GeoPoint(26.5, 56.5), moved.corners().get(2));
        assertEquals(SQUARE.corners().get(0), moved.corners().get(0));
        assertEquals(new GeoPoint(26, 56), SQUARE.corners().get(2), "the original is unchanged");
        assertTrue(moved.isValid());
    }

    @Test
    void movingTheWholeShapeMovesEveryCorner() {
        ZoneEditModel moved = SQUARE.moveAll(0.5, -1.0);

        assertEquals(List.of(new GeoPoint(25.5, 54), new GeoPoint(25.5, 55), new GeoPoint(26.5, 55), new GeoPoint(26.5, 54)),
                moved.corners());
    }

    @Test
    void aCornerIsInsertedAfterTheFirstCornerOfItsEdge() {
        ZoneEditModel more = SQUARE.insertCorner(1, SQUARE.edgeMidpoint(1));

        assertEquals(5, more.corners().size());
        assertEquals(new GeoPoint(25.5, 56), more.corners().get(2));
        assertEquals(new GeoPoint(25.5, 55), SQUARE.edgeMidpoint(3), "the last edge closes the shape");
        assertThrows(IndexOutOfBoundsException.class, () -> SQUARE.insertCorner(4, new GeoPoint(0, 0)));
    }

    @Test
    void aCornerIsDeletedButNeverBelowThree() {
        ZoneEditModel three = SQUARE.deleteCorner(3);

        assertEquals(3, three.corners().size());
        assertFalse(three.canDeleteCorner());
        assertSame(three, three.deleteCorner(0), "a triangle keeps its corners");
        assertTrue(SQUARE.canDeleteCorner());
    }

    @Test
    void aCrossingShapeOrTooFewCornersIsInvalidWithTheReason() {
        // Dragging corner 1 across the opposite edge makes a bow tie.
        ZoneEditModel bowTie = SQUARE.moveCorner(1, new GeoPoint(26.5, 55.5)).moveCorner(2, new GeoPoint(24.5, 55.5));

        assertFalse(bowTie.isValid());
        assertNotNull(bowTie.problem());
        assertEquals("A restricted area needs at least 3 corners.",
                new ZoneEditModel(List.of(new GeoPoint(25, 55), new GeoPoint(26, 56))).problem());
        assertNull(SQUARE.problem());
    }

    @Test
    void theHitTestsFindTheCornerTheEdgeHandleAndTheInside() {
        List<double[]> screen = List.of(new double[] {100, 100}, new double[] {200, 100}, new double[] {200, 200},
                new double[] {100, 200});

        assertEquals(2, ZoneEditModel.cornerAt(screen, 196, 203, 8));
        assertEquals(-1, ZoneEditModel.cornerAt(screen, 150, 150, 8));
        assertEquals(1, ZoneEditModel.edgeMidpointAt(screen, 203, 151, 8), "the right edge's midpoint");
        assertEquals(3, ZoneEditModel.edgeMidpointAt(screen, 100, 150, 8), "the closing edge");
        assertTrue(ZoneEditModel.inside(screen, 150, 150));
        assertFalse(ZoneEditModel.inside(screen, 250, 150));
    }
}
