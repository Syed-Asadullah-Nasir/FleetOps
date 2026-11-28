package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.ui.map.LiveMapPanel.OverlayHit;
import com.fleetops.ui.map.OverlayState.Overlay;
import java.awt.Point;
import java.awt.event.KeyEvent;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The measure tool of the live map (approved extension, UI only). */
@Tag("ui")
class MeasureToolTest {

    private LiveMapPanel panel;

    @BeforeEach
    void setUp() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            panel = new LiveMapPanel(MapSnapshot::empty, null);
            panel.setSize(1280, 800);
            panel.doLayout();
            panel.apply(new MapSnapshot(List.of(), List.of(), List.of(LiveMapPanelTest.vessel(1, 26.0, 52.0,
                    VesselState.NORMAL)), List.of(), List.of()), List.of());
            panel.fitToWater();
        });
    }

    private void onEdt(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    @Test
    void theMeasureToggleIsOnlyOfferedWhereTheScreenTurnsItOn() throws Exception {
        onEdt(() -> {
            panel.setMeasureEnabled(true);
            panel.setMode(MapMode.MEASURE);
            panel.setMeasureEnabled(false);
        });

        assertEquals(MapMode.VIEW, panel.getMode(), "turning it off ends a measurement (Operator screen: never on)");
    }

    @Test
    void clicksAddPointsAndNeverSelectAVessel() throws Exception {
        Point vessel = new Point();
        onEdt(() -> {
            panel.setMeasureEnabled(true);
            panel.setMode(MapMode.MEASURE);
            vessel.setLocation(panel.viewport().screenX(52.0), panel.viewport().screenY(26.0));
            panel.clickAt(vessel.x, vessel.y, 1);
            panel.clickAt(vessel.x + 200, vessel.y + 100, 1);
            panel.clickAt(vessel.x + 300, vessel.y - 50, 1);
        });

        assertEquals(3, panel.getMeasure().points().size());
        assertEquals(2, panel.getMeasure().legsNm().size());
        assertNull(panel.getSelectedVessel());
        assertTrue(panel.getMeasure().totalNm() > 0);
    }

    @Test
    void backspaceRemovesTheLastPointAndEscapeClears() throws Exception {
        onEdt(() -> {
            panel.setMode(MapMode.MEASURE);
            panel.clickAt(300, 300, 1);
            panel.clickAt(500, 400, 1);
            panel.pressKey(KeyEvent.VK_BACK_SPACE);
        });
        assertEquals(1, panel.getMeasure().points().size());

        onEdt(() -> panel.pressKey(KeyEvent.VK_ESCAPE));
        assertTrue(panel.getMeasure().points().isEmpty());
        assertEquals(MapMode.MEASURE, panel.getMode(), "Escape clears; the tool stays on");
    }

    @Test
    void pickingAPointOrDrawingAZoneTurnsMeasureOffAndTheOtherWayRound() throws Exception {
        onEdt(() -> {
            panel.setMode(MapMode.MEASURE);
            panel.clickAt(300, 300, 1);
            panel.setMode(MapMode.PICK_POINT);
        });
        assertTrue(panel.getMeasure().points().isEmpty());

        onEdt(() -> {
            panel.setMode(MapMode.DRAW_POLYGON);
            panel.clickAt(300, 300, 1);
            panel.setMode(MapMode.MEASURE);
        });
        assertTrue(panel.getDraftPolygon().isEmpty(), "starting to measure ends the drawing");
    }

    @Test
    void theMeasureOverlayShowsWhileMeasuringAndItsClearLinkClears() throws Exception {
        onEdt(() -> {
            panel.setMode(MapMode.MEASURE);
            panel.clickAt(300, 400, 1);
            panel.clickAt(600, 450, 1);
        });
        OverlayHit hit = panel.overlayHits().stream().filter(h -> h.overlay() == Overlay.MEASURE).findFirst().orElseThrow();

        onEdt(() -> panel.overlayClick(hit.area().getMaxX() - 20, hit.area().getY() + 32));

        assertTrue(panel.getMeasure().points().isEmpty());
        onEdt(() -> panel.setMode(MapMode.VIEW));
        assertFalse(panel.overlayHits().stream().anyMatch(h -> h.overlay() == Overlay.MEASURE));
    }
}
