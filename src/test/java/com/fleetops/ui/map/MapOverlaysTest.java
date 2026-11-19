package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import com.fleetops.ui.map.LiveMapPanel.OverlayHit;
import com.fleetops.ui.map.OverlayState.Overlay;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The collapsible overlays of the live map: headers, chips, Layers, stacking and click routing. */
class MapOverlaysTest {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 800;
    private static final List<GeoPoint> WATER = List.of(new GeoPoint(29.8, 48.6), new GeoPoint(26.3, 55.0),
            new GeoPoint(26.5, 56.4), new GeoPoint(25.0, 60.0), new GeoPoint(22.5, 60.0), new GeoPoint(24.5, 57.2),
            new GeoPoint(24.8, 53.0), new GeoPoint(29.5, 48.3));
    /** An area at the very top of the water, so its label would go above the map. */
    private static final ZoneShape TOP_ZONE = new ZoneShape(2, "Northern Gulf Patrol Area", "Exercise", RiskLevel.MEDIUM,
            List.of(new GeoPoint(29.7, 48.5), new GeoPoint(29.7, 49.5), new GeoPoint(29.2, 49.5), new GeoPoint(29.2, 48.5)));

    private final List<Object> events = new ArrayList<>();
    private LiveMapPanel panel;

    @BeforeEach
    void setUp() throws Exception {
        onEdt(() -> {
            panel = new LiveMapPanel(MapSnapshot::empty, null);
            panel.setSize(WIDTH, HEIGHT);
            panel.doLayout();
            panel.addMapListener(new MapListener() {
                @Override
                public void vesselSelected(MapSnapshot.VesselMark vessel) {
                    events.add(vessel == null ? "deselected" : "selected " + vessel.vesselId());
                }
            });
            panel.apply(new MapSnapshot(WATER, List.of(), List.of(LiveMapPanelTest.vessel(1, 26.0, 52.0, VesselState.NORMAL)),
                    List.of(), List.of(TOP_ZONE)), List.of());
        });
    }

    private static void onEdt(Runnable work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
        } else {
            SwingUtilities.invokeAndWait(work);
        }
    }

    private OverlayHit hit(Overlay overlay) {
        return panel.overlayHits().stream().filter(h -> h.overlay() == overlay).findFirst().orElse(null);
    }

    private void click(double x, double y) throws Exception {
        onEdt(() -> {
            int ix = (int) x;
            int iy = (int) y;
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, 0, InputEvent.BUTTON1_DOWN_MASK, ix, iy, 1,
                    false, MouseEvent.BUTTON1));
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_RELEASED, 0, 0, ix, iy, 1, false, MouseEvent.BUTTON1));
        });
    }

    @Test
    void theLegendStartsCollapsedAndItsChipOpensIt() throws Exception {
        OverlayHit chip = hit(Overlay.LEGEND);
        assertTrue(panel.overlays().isCollapsed(Overlay.LEGEND));

        click(chip.header().getCenterX(), chip.header().getCenterY());

        assertTrue(panel.overlays().isOpen(Overlay.LEGEND));
        assertTrue(hit(Overlay.LEGEND).area().getHeight() > chip.area().getHeight(), "the whole legend is shown");
    }

    @Test
    void aClickOnAnOverlayNeverSelectsAVesselOrPansTheMap() throws Exception {
        onEdt(() -> panel.selectVessel(1, false));
        OverlayHit card = hit(Overlay.VESSEL_CARD);
        GeoPoint centre = panel.viewport().getCenter();
        events.clear();

        click(card.area().getCenterX(), card.area().getMaxY() - 5);

        assertEquals(1, panel.getSelectedVessel().vesselId(), "the selection stays");
        assertTrue(events.isEmpty());
        assertEquals(centre, panel.viewport().getCenter());
        assertTrue(panel.overlays().isOpen(Overlay.VESSEL_CARD), "only the header collapses it");

        click(card.header().getCenterX(), card.header().getCenterY());
        assertTrue(panel.overlays().isCollapsed(Overlay.VESSEL_CARD));
        assertEquals(1, panel.getSelectedVessel().vesselId());
    }

    @Test
    void hideAllHidesEveryOverlayAndShowAllBringsThemBackOpen() throws Exception {
        onEdt(panel::hideAllOverlays);

        assertTrue(panel.overlayHits().isEmpty());
        assertFalse(panel.titleTextVisible());

        onEdt(panel::showAllOverlays);
        assertTrue(panel.titleTextVisible());
        assertTrue(panel.overlays().isOpen(Overlay.LEGEND));
        assertTrue(panel.titleText().contains("vessel"));
    }

    @Test
    void aLongTitleNeverCoversTheToolbarButtons() throws Exception {
        onEdt(() -> {
            panel.setTitle("Drawing a new area: click to add corners, double-click to close");
            panel.setSize(700, 500);
            panel.validate();
            javax.swing.JLabel title = panel.titleLabel();
            java.awt.Rectangle titleBounds = javax.swing.SwingUtilities.convertRectangle(title.getParent(), title.getBounds(), panel);
            for (javax.swing.AbstractButton button : buttonsOf(panel)) {
                java.awt.Rectangle b = javax.swing.SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), panel);
                if (button.isVisible()) {
                    assertFalse(titleBounds.intersects(b), "the title covers " + button.getText());
                }
            }
        });
    }

    private static List<javax.swing.AbstractButton> buttonsOf(java.awt.Container root) {
        List<javax.swing.AbstractButton> found = new ArrayList<>();
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof javax.swing.AbstractButton b) {
                found.add(b);
            }
            if (c instanceof java.awt.Container k) {
                found.addAll(buttonsOf(k));
            }
        }
        return found;
    }

    @Test
    void theTitleChipCollapsesToItsName() throws Exception {
        onEdt(() -> panel.toggleOverlay(Overlay.TITLE));

        assertEquals(LiveMapPanel.DEFAULT_TITLE, panel.titleText());
    }

    @Test
    void zoneLabelsStayInsideTheMapBelowTheTitleAndCollapseToOneChip() throws Exception {
        OverlayHit label = hit(Overlay.ZONE_LABELS);
        assertNotNull(label);
        Rectangle2D box = label.area();
        assertTrue(box.getY() >= 46, "below the header with the title chip: " + box);
        assertTrue(box.getX() >= MapPainter.MARGIN && box.getMaxX() <= WIDTH - MapPainter.MARGIN, "not clipped: " + box);

        click(box.getCenterX(), box.getCenterY());

        assertTrue(panel.overlays().isCollapsed(Overlay.ZONE_LABELS));
        assertEquals(1, panel.overlayHits().stream().filter(h -> h.overlay() == Overlay.ZONE_LABELS).count());
    }

    @Test
    void aZoneLabelNeverCoversTheScaleBarAndNorthArrow() throws Exception {
        ZoneShape low = new ZoneShape(3, "Southern Patrol", "Exercise", RiskLevel.LOW, List.of(new GeoPoint(22.6, 59.6),
                new GeoPoint(22.6, 59.95), new GeoPoint(22.4, 59.95), new GeoPoint(22.4, 59.6)));
        onEdt(() -> panel.apply(new MapSnapshot(WATER, List.of(), List.of(), List.of(), List.of(low)), List.of()));

        Rectangle2D label = hit(Overlay.ZONE_LABELS).area();
        Rectangle2D corner = new Rectangle2D.Double(WIDTH - 170.0, HEIGHT - 120.0, 170, 120);
        assertFalse(label.intersects(corner), label.toString());
    }

    @Test
    void overlaysAndChipsDoNotCoverEachOtherOnASmallMap() throws Exception {
        onEdt(() -> {
            panel.setSize(360, 320);
            panel.selectVessel(1, false);
            panel.toggleOverlay(Overlay.ZONE_LABELS);
            panel.toggleOverlay(Overlay.READOUT);
        });

        List<OverlayHit> hits = panel.overlayHits();
        for (int i = 0; i < hits.size(); i++) {
            for (int j = i + 1; j < hits.size(); j++) {
                assertFalse(hits.get(i).area().intersects(hits.get(j).area()),
                        hits.get(i).overlay() + " covers " + hits.get(j).overlay());
            }
        }
    }
}
