package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Editing a closed polygon with the mouse on the map (approved extension "Edit a zone with the mouse"). */
@Tag("ui")
class MapZoneEditTest {

    private static final List<GeoPoint> WATER = List.of(new GeoPoint(29.8, 48.6), new GeoPoint(26.3, 55.0),
            new GeoPoint(25.0, 60.0), new GeoPoint(22.5, 60.0), new GeoPoint(24.8, 53.0), new GeoPoint(29.5, 48.3));
    private static final List<GeoPoint> SQUARE = List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56),
            new GeoPoint(26, 55));

    private LiveMapPanel panel;
    private final List<List<GeoPoint>> changes = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            panel = new LiveMapPanel(MapSnapshot::empty, null);
            panel.setSize(1000, 700);
            panel.doLayout();
            panel.apply(new MapSnapshot(WATER, List.of(), List.of(), List.of(), List.of()), List.of());
            panel.addMapListener(new MapListener() {
                @Override
                public void polygonChanged(List<GeoPoint> corners) {
                    changes.add(corners);
                }
            });
            panel.setMode(MapMode.DRAW_POLYGON);
            panel.setDraftPolygon(SQUARE, true);
        });
    }

    private Point screen(GeoPoint p) {
        MapViewport vp = panel.viewport();
        return new Point((int) Math.round(vp.screenX(p.lng())), (int) Math.round(vp.screenY(p.lat())));
    }

    private void drag(Point from, Point to, boolean right) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            int button = right ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1;
            int mask = right ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK;
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, 0, mask, from.x, from.y, 1, right, button));
            int steps = 5;
            for (int i = 1; i <= steps; i++) {
                int x = from.x + (to.x - from.x) * i / steps;
                int y = from.y + (to.y - from.y) * i / steps;
                panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_DRAGGED, 0, mask, x, y, 1, false, button));
            }
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_RELEASED, 0, 0, to.x, to.y, 1, false, button));
        });
    }

    private static void assertNear(GeoPoint expected, GeoPoint actual) {
        assertEquals(expected.lat(), actual.lat(), 0.02, actual.toString());
        assertEquals(expected.lng(), actual.lng(), 0.02, actual.toString());
    }

    @Test
    void draggingACornerMovesOnlyThatCornerWithALivePreview() throws Exception {
        Point corner = screen(SQUARE.get(2));
        Point target = screen(new GeoPoint(26.4, 56.3));

        drag(corner, target, false);

        List<GeoPoint> after = panel.getDraftPolygon();
        assertEquals(4, after.size());
        assertNear(new GeoPoint(26.4, 56.3), after.get(2));
        assertEquals(SQUARE.get(0), after.get(0));
        assertTrue(changes.size() >= 5, "the screen hears every step of the drag");
        assertTrue(panel.isDraftValid());
    }

    @Test
    void draggingInsideMovesTheWholeShapeAndTheMapStays() throws Exception {
        GeoPoint centreBefore = panel.viewport().getCenter();
        Point inside = screen(new GeoPoint(25.5, 55.5));
        Point target = screen(new GeoPoint(25.0, 54.0));

        drag(inside, target, false);

        List<GeoPoint> after = panel.getDraftPolygon();
        assertNear(new GeoPoint(24.5, 53.5), after.get(0));
        assertNear(new GeoPoint(25.5, 54.5), after.get(2));
        assertEquals(centreBefore, panel.viewport().getCenter(), "the drag moved the shape, not the map");
    }

    @Test
    void draggingAnEdgeHandleInsertsACorner() throws Exception {
        Point midpoint = screen(new GeoPoint(25.5, 56));
        Point target = screen(new GeoPoint(25.5, 56.5));

        drag(midpoint, target, false);

        List<GeoPoint> after = panel.getDraftPolygon();
        assertEquals(5, after.size());
        assertNear(new GeoPoint(25.5, 56.5), after.get(2));
    }

    @Test
    void aRightClickOnACornerDeletesItButNeverBelowThree() throws Exception {
        drag(screen(SQUARE.get(3)), screen(SQUARE.get(3)), true);
        assertEquals(3, panel.getDraftPolygon().size());

        drag(screen(SQUARE.get(0)), screen(SQUARE.get(0)), true);
        assertEquals(3, panel.getDraftPolygon().size(), "a triangle keeps its corners");
    }

    @Test
    void aShapeThatCrossesItselfIsInvalidWithTheReason() throws Exception {
        // Drag corner 2 across the shape to below corner 1: the edges cross.
        drag(screen(SQUARE.get(2)), screen(new GeoPoint(24.5, 55.5)), false);

        assertFalse(panel.isDraftValid());
        assertNotNull(panel.draftProblem());
    }

    @Test
    void aDragOutsideTheShapePansTheMapAsBefore() throws Exception {
        GeoPoint centreBefore = panel.viewport().getCenter();
        drag(screen(new GeoPoint(23.5, 58.0)), screen(new GeoPoint(23.0, 57.0)), false);

        assertEquals(SQUARE, panel.getDraftPolygon());
        assertNotEquals(centreBefore, panel.viewport().getCenter());
    }

    @Test
    void anOpenPolygonIsNotEditedByDragging() throws Exception {
        SwingUtilities.invokeAndWait(() -> panel.setDraftPolygon(SQUARE, false));

        drag(screen(SQUARE.get(2)), screen(new GeoPoint(26.4, 56.3)), false);

        assertEquals(SQUARE, panel.getDraftPolygon());
    }
}
