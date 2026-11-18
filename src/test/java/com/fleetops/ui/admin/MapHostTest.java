package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class MapHostTest {

    /** Remembers the polygons it is told about. */
    private static final class Recorder implements MapListener {
        final List<List<GeoPoint>> changes = new ArrayList<>();

        @Override
        public void polygonChanged(List<GeoPoint> corners) {
            changes.add(corners);
        }
    }

    @Test
    void theMapMovesToTheShownTabAndOnlyThatTabGetsItsClicks() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            LiveMapPanel map = new LiveMapPanel(MapSnapshot::empty, null);
            MapHost host = new MapHost(map);
            JPanel fleet = new JPanel(new BorderLayout());
            JPanel areas = new JPanel(new BorderLayout());
            Recorder fleetClicks = new Recorder();
            Recorder areaClicks = new Recorder();

            host.showIn(fleet, fleetClicks);
            assertSame(fleet, map.getParent());

            host.showIn(areas, areaClicks);
            assertSame(areas, map.getParent());
            assertEquals(0, fleet.getComponentCount(), "the map left the fleet tab");
            assertSame(areaClicks, host.listener());

            map.setMode(MapMode.DRAW_POLYGON);
            map.setDraftPolygon(List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56)), true);
            map.clearDraft();
            assertTrue(fleetClicks.changes.isEmpty());
            assertTrue(!areaClicks.changes.isEmpty());
        });
    }

    @Test
    void showingTheMapResetsItToViewMode() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            LiveMapPanel map = new LiveMapPanel(MapSnapshot::empty, null);
            MapHost host = new MapHost(map);
            JPanel slot = new JPanel(new BorderLayout());
            host.showIn(slot, new Recorder());
            map.setMode(MapMode.PICK_POINT);

            host.showIn(slot, new Recorder());

            assertEquals(MapMode.VIEW, map.getMode());
            assertEquals(1, slot.getComponentCount());
        });
    }
}
