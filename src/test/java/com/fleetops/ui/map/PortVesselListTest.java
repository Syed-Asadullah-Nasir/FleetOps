package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import java.awt.event.KeyEvent;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The list of vessels at a port: header, scrolling, selection, keyboard and in-place updates. */
@Tag("ui")
class PortVesselListTest {

    private static final PortMark BANDAR = new PortMark(1, "BND-1", "Bandar Abbas", new GeoPoint(26.5, 56.0));

    private final List<Integer> chosen = new ArrayList<>();
    private final AtomicInteger closed = new AtomicInteger();
    private final AtomicInteger zoomed = new AtomicInteger();
    private PortVesselList list;

    private static List<VesselMark> vessels(int count, VesselState state) {
        List<VesselMark> vessels = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            vessels.add(new VesselMark(i, "MV-" + i, "Vessel " + i, BANDAR.location(), 0, 0, 5000, VesselStatus.IDLE, state,
                    null, null, null, List.of(), BANDAR, false, null, LocalDateTime.of(2026, 11, 19, 12, 0).minusMinutes(i)));
        }
        return vessels;
    }

    /** Lays out a component tree that is not on screen. */
    private static void layoutTree(java.awt.Container root) {
        root.doLayout();
        for (java.awt.Component child : root.getComponents()) {
            if (child instanceof java.awt.Container container) {
                layoutTree(container);
            }
        }
    }

    private void show(List<VesselMark> vessels, Integer selected, int mapHeight) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (list == null) {
                list = new PortVesselList(chosen::add, closed::incrementAndGet, zoomed::incrementAndGet);
            }
            list.show(BANDAR, vessels, selected, mapHeight);
            list.setSize(list.getPreferredSize());
            layoutTree(list);
        });
    }

    @Test
    void theHeaderNamesThePortAndCountsTheVessels() throws Exception {
        show(vessels(10, VesselState.NORMAL), null, 800);

        assertEquals("Bandar Abbas · 10 vessels", list.headerText());
    }

    @Test
    void theListShowsAtMostEightRowsAndHasAVerticalScrollbarForMore() throws Exception {
        show(vessels(40, VesselState.NORMAL), null, 1000);

        assertEquals(8, list.visibleRows());
        assertEquals(PortVesselList.ROW_HEIGHT * 8 + 34 + 1, list.getPreferredSize().height);
        assertEquals(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                list.scrollPane().getVerticalScrollBarPolicy());
    }

    @Test
    void aShortMapLimitsTheListToSixtyPercentOfItsHeight() throws Exception {
        show(vessels(40, VesselState.NORMAL), null, 300);

        assertEquals(5, list.visibleRows(), "60 percent of 300 minus the header, in rows");
        assertTrue(list.getPreferredSize().height <= 300 * 0.6 + 1);
    }

    @Test
    void aFewVesselsNeedNoScrollingSpace() throws Exception {
        show(vessels(3, VesselState.NORMAL), null, 800);

        assertEquals(PortVesselList.ROW_HEIGHT * 3 + 34 + 1, list.getPreferredSize().height);
    }

    @Test
    void theSelectedVesselsRowIsHighlightedAndBroughtIntoView() throws Exception {
        show(vessels(40, VesselState.NORMAL), 35, 1000);

        SwingUtilities.invokeAndWait(() -> {
            int index = list.rows().getSelectedIndex();
            assertEquals(34, index);
            assertTrue(list.scrollPane().getVerticalScrollBar().getValue() > 0, "the scroll position moved to the row");
        });
        assertTrue(chosen.isEmpty(), "showing a selection does not select again");
    }

    @Test
    void clickingARowSelectsThatVessel() throws Exception {
        show(vessels(5, VesselState.NORMAL), null, 800);

        SwingUtilities.invokeAndWait(() -> {
            java.awt.Rectangle row = list.rows().getCellBounds(2, 2);
            java.awt.event.MouseEvent click = new java.awt.event.MouseEvent(list.rows(),
                    java.awt.event.MouseEvent.MOUSE_CLICKED, 0, 0, row.x + 20, row.y + 5, 1, false);
            for (java.awt.event.MouseListener l : list.rows().getMouseListeners()) {
                l.mouseClicked(click);
            }
        });

        assertEquals(List.of(3), chosen);
    }

    @Test
    void enterSelectsTheHighlightedRowAndEscapeCloses() throws Exception {
        show(vessels(5, VesselState.NORMAL), 4, 800);

        SwingUtilities.invokeAndWait(() -> {
            Object enter = list.rows().getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0));
            list.rows().getActionMap().get(enter).actionPerformed(null);
            Object escape = list.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
            list.getActionMap().get(escape).actionPerformed(null);
        });

        assertEquals(List.of(4), chosen);
        assertEquals(1, closed.get());
    }

    @Test
    void updatingTheRowsKeepsTheScrollPosition() throws Exception {
        show(vessels(40, VesselState.NORMAL), null, 1000);
        SwingUtilities.invokeAndWait(() -> list.scrollPane().getVerticalScrollBar().setValue(120));
        int before = list.scrollPane().getVerticalScrollBar().getValue();

        show(vessels(40, VesselState.LOW_FUEL), null, 1000);

        assertEquals(before, list.scrollPane().getVerticalScrollBar().getValue());
        assertEquals(40, list.rows().getModel().getSize());
    }

    @Test
    void theCloseButtonClosesAndZoomToPortZooms() throws Exception {
        show(vessels(10, VesselState.NORMAL), null, 800);

        SwingUtilities.invokeAndWait(() -> {
            list.closeButton().doClick();
            list.zoomButton().doClick();
        });

        assertEquals(1, closed.get());
        assertEquals(1, zoomed.get());
        assertEquals("Close", list.closeButton().getAccessibleContext().getAccessibleName());
    }

    @Test
    void clicksOnTheListNeverReachTheMapBelow() {
        list = new PortVesselList(chosen::add, closed::incrementAndGet, zoomed::incrementAndGet);

        assertTrue(list.getMouseListeners().length > 0, "the list takes its own clicks: the map neither pans nor closes it");
        assertTrue(list.getMouseMotionListeners().length > 0);
    }

    @Test
    void theStatusTextUsesTheFleetTableWordsAndNotesAPortInAZone() {
        VesselMark plain = vessels(1, VesselState.LOW_FUEL).get(0);
        VesselMark inZone = new VesselMark(2, "MV-2", "Vessel 2", BANDAR.location(), 0, 0, 5000, VesselStatus.IDLE,
                VesselState.SHELTERING, null, null, null, List.of(), BANDAR, false, "Hormuz Red Zone");

        assertEquals("Low fuel", PortVesselList.statusText(plain));
        assertEquals("At port, waiting for a route · port in restricted area", PortVesselList.statusText(inZone));
    }
}
