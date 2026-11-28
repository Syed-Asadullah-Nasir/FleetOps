package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.AlertMark;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The live map panel: modes (FR-17, FR-23, FR-55), drawing (FR-22, FR-53, FR-54), live updates
 * (NFR-02, NFR-03) and its subscription. Runs without a window; painting goes into an image.
 */
@Tag("ui")
class LiveMapPanelTest {

    private static final int WIDTH = 1280;
    private static final int HEIGHT = 800;
    private static final List<GeoPoint> WATER = List.of(new GeoPoint(29.8, 48.6), new GeoPoint(26.3, 55.0),
            new GeoPoint(26.5, 56.4), new GeoPoint(25.0, 60.0), new GeoPoint(22.5, 60.0), new GeoPoint(24.5, 57.2),
            new GeoPoint(24.8, 53.0), new GeoPoint(29.5, 48.3));
    private static final ZoneShape ZONE = new ZoneShape(1, "Red Zone", "Strait closed", RiskLevel.HIGH,
            List.of(new GeoPoint(26.0, 56.0), new GeoPoint(26.0, 56.8), new GeoPoint(26.8, 56.8), new GeoPoint(26.8, 56.0)));
    private static final PortMark MUSCAT = new PortMark(7, "MCT-1", "Muscat", new GeoPoint(23.6, 58.6));

    private final AtomicReference<MapSnapshot> data = new AtomicReference<>(MapSnapshot.empty());
    private final AtomicInteger loads = new AtomicInteger();
    private final AtomicReference<RuntimeException> failure = new AtomicReference<>();
    private final List<Object> events = Collections.synchronizedList(new ArrayList<>());
    private final List<MapSnapshot> loadedSnapshots = Collections.synchronizedList(new ArrayList<>());
    private LiveMapPanel panel;

    private final MapDataSource source = () -> {
        loads.incrementAndGet();
        RuntimeException e = failure.get();
        if (e != null) {
            throw e;
        }
        return data.get();
    };

    private final MapListener recorder = new MapListener() {
        @Override
        public void vesselSelected(VesselMark vessel) {
            events.add(vessel == null ? "deselected" : "selected " + vessel.vesselId());
        }

        @Override
        public void pointPicked(GeoPoint point) {
            events.add(point);
        }

        @Override
        public void polygonChanged(List<GeoPoint> corners) {
            events.add("changed " + corners.size());
        }

        @Override
        public void polygonClosed(List<GeoPoint> corners) {
            events.add("closed " + corners.size());
        }

        @Override
        public void snapshotLoaded(MapSnapshot snapshot) {
            loadedSnapshots.add(snapshot);
        }

        @Override
        public void portSelected(PortMark port) {
            events.add("port " + port.portId());
        }

        @Override
        public void zoneSelected(ZoneShape zone) {
            events.add("zone " + zone.areaId());
        }
    };

    static VesselMark vessel(int id, double lat, double lng, VesselState state, AlertMark... alerts) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, new GeoPoint(lat, lng), 12, 90, 5000,
                VesselStatus.ON_VOYAGE, state, 7, "Muscat", VoyageStatus.IN_TRANSIT, List.of(alerts));
    }

    static MapSnapshot snapshot(List<VesselMark> vessels) {
        List<RouteLine> routes = vessels.isEmpty() ? List.of()
                : List.of(new RouteLine(10, vessels.get(0).vesselId(),
                        List.of(vessels.get(0).position(), new GeoPoint(25.5, 57.0), MUSCAT.location()), 2, 210));
        return new MapSnapshot(WATER, List.of(MUSCAT), vessels, routes, List.of(ZONE));
    }

    /** Fifteen vessels spread over the water, like the TA's data. */
    static List<VesselMark> fleet() {
        List<VesselMark> list = new ArrayList<>();
        VesselState[] states = VesselState.values();
        for (int i = 0; i < 15; i++) {
            double t = i / 14.0;
            list.add(vessel(i + 1, 28.8 - t * 4.2, 49.5 + t * 9.0, states[i % states.length],
                    i % 4 == 0 ? new AlertMark[] {new AlertMark(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Low fuel")}
                            : new AlertMark[0]));
        }
        return list;
    }

    @BeforeEach
    void setUp() throws Exception {
        onEdt(() -> {
            panel = new LiveMapPanel(source, null);
            panel.setSize(WIDTH, HEIGHT);
            panel.doLayout();
            panel.addMapListener(recorder);
        });
    }

    private static void onEdt(Runnable work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
        } else {
            SwingUtilities.invokeAndWait(work);
        }
    }

    private void show(MapSnapshot snapshot) throws Exception {
        onEdt(() -> panel.apply(snapshot, List.of()));
    }

    private BufferedImage paint() throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        onEdt(() -> {
            Graphics2D g = image.createGraphics();
            try {
                panel.paint(g);
            } finally {
                g.dispose();
            }
        });
        return image;
    }

    private Point screen(GeoPoint p) {
        MapViewport vp = panel.viewport();
        return new Point((int) Math.round(vp.screenX(p.lng())), (int) Math.round(vp.screenY(p.lat())));
    }

    private CountDownLatch awaitLoad() {
        CountDownLatch latch = new CountDownLatch(1);
        panel.setAfterApply(latch::countDown);
        return latch;
    }

    // --- modes ---------------------------------------------------------------------------------------

    @Test
    void viewModeClickSelectsTheVesselAndShowsItsDetails() throws Exception {
        show(snapshot(List.of(vessel(1, 25.5, 54.0, VesselState.NORMAL), vessel(2, 26.0, 52.0, VesselState.NORMAL))));
        Point p = screen(new GeoPoint(25.5, 54.0));

        onEdt(() -> panel.clickAt(p.x + 5, p.y - 4, 1));

        assertEquals(1, panel.getSelectedVessel().vesselId());
        assertEquals(List.of("selected 1"), events);
        BufferedImage image = paint();
        assertNotNull(image, "the details card paints without error (FR-55)");

        onEdt(() -> panel.clickAt(5, HEIGHT / 2.0, 1));
        assertNull(panel.getSelectedVessel());
        onEdt(() -> panel.clickAt(p.x, p.y, 1));
        onEdt(() -> panel.pressKey(KeyEvent.VK_ESCAPE));
        assertEquals(List.of("selected 1", "deselected", "selected 1", "deselected"), events);
    }

    @Test
    void pickPointModeReportsTheClickedPosition() throws Exception {
        show(snapshot(List.of()));
        onEdt(() -> panel.setMode(MapMode.PICK_POINT));

        onEdt(() -> panel.clickAt(640, 400, 1));

        GeoPoint expected = panel.viewport().toGeo(640, 400);
        assertEquals(List.of(expected), events);
        assertEquals(expected, panel.getPickedPoint());
        assertEquals(expected, panel.toGeoPoint(new Point(640, 400)));
        onEdt(() -> panel.pressKey(KeyEvent.VK_ESCAPE));
        assertNull(panel.getPickedPoint());
    }

    @Test
    void drawPolygonAddsCornersClosesOnDoubleClickAndBackspaceRemoves() throws Exception {
        show(snapshot(List.of()));
        onEdt(() -> panel.setMode(MapMode.DRAW_POLYGON));

        onEdt(() -> {
            panel.clickAt(500, 300, 1);
            panel.clickAt(600, 300, 1);
            panel.clickAt(2, 2, 2);
        });
        assertFalse(panel.isDraftClosed(), "two corners cannot be closed");
        onEdt(() -> {
            panel.clickAt(600, 400, 1);
            panel.clickAt(600, 400, 2);
        });

        assertTrue(panel.isDraftClosed());
        assertEquals(3, panel.getDraftPolygon().size());
        assertEquals(List.of("changed 1", "changed 2", "changed 3", "closed 3"), events);
        paint();

        onEdt(() -> panel.clickAt(700, 500, 1));
        assertEquals(3, panel.getDraftPolygon().size(), "a closed polygon takes no more corners");
        onEdt(() -> panel.pressKey(KeyEvent.VK_BACK_SPACE));
        assertFalse(panel.isDraftClosed());
        assertEquals(2, panel.getDraftPolygon().size());
        onEdt(() -> panel.pressKey(KeyEvent.VK_ESCAPE));
        assertTrue(panel.getDraftPolygon().isEmpty());
    }

    @Test
    void switchingModeClearsTheDrawing() throws Exception {
        show(snapshot(List.of()));
        onEdt(() -> {
            panel.setMode(MapMode.DRAW_POLYGON);
            panel.clickAt(500, 300, 1);
            panel.setMode(MapMode.VIEW);
        });
        assertTrue(panel.getDraftPolygon().isEmpty());
        assertEquals(MapMode.VIEW, panel.getMode());
        assertEquals("changed 0", events.get(events.size() - 1));
    }

    @Test
    void editingStartsFromAnExistingPolygon() throws Exception {
        onEdt(() -> panel.setDraftPolygon(ZONE.corners(), true));
        assertEquals(ZONE.corners(), panel.getDraftPolygon());
        assertTrue(panel.isDraftClosed());
    }

    // --- drawing ---------------------------------------------------------------------------------------

    @Test
    void waterAndVesselsAreDrawnInTheirColours() throws Exception {
        show(snapshot(List.of(vessel(1, 25.5, 54.0, VesselState.ROUTE_BLOCKED), vessel(2, 26.6, 53.0,
                VesselState.HELP_REQUESTED))));

        BufferedImage image = paint();

        Point water = screen(new GeoPoint(25.2, 55.8));
        assertEquals(MapStyle.WATER.getRGB(), image.getRGB(water.x, water.y));
        Point blocked = screen(new GeoPoint(25.5, 54.0));
        assertEquals(MapStyle.VESSEL_BLOCKED.getRGB(), image.getRGB(blocked.x, blocked.y));
        Point help = screen(new GeoPoint(26.6, 53.0));
        assertEquals(MapStyle.VESSEL_HELP.getRGB(), image.getRGB(help.x, help.y));
        Point land = screen(new GeoPoint(29.0, 55.0));
        assertTrue(close(MapStyle.LAND.getRGB(), image.getRGB(land.x, land.y)), "land, possibly under a grid line");
    }

    private static VesselMark vesselAtPort(int id, PortMark port) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, port.location(), 0, 0, 5000, VesselStatus.IDLE,
                VesselState.NORMAL, null, null, null, List.of(), port, false, null);
    }

    // --- fixed pixel sizes at every zoom and map size -------------------------------------------------

    /** The box, in pixels, of the pixels of one colour in a window around a point; {@code null} if none. */
    private static int[] extent(BufferedImage image, Point at, int colour, int half) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int x = Math.max(0, at.x - half); x <= Math.min(image.getWidth() - 1, at.x + half); x++) {
            for (int y = Math.max(0, at.y - half); y <= Math.min(image.getHeight() - 1, at.y + half); y++) {
                if (image.getRGB(x, y) == colour) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        return minX > maxX ? null : new int[] {maxX - minX + 1, maxY - minY + 1};
    }

    private BufferedImage paintAt(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        onEdt(() -> {
            panel.setSize(width, height);
            panel.doLayout();
            Graphics2D g = image.createGraphics();
            try {
                panel.paint(g);
            } finally {
                g.dispose();
            }
        });
        return image;
    }

    /** Zooms until the scale bar shows the given length. */
    private void zoomToBar(double nm) throws Exception {
        onEdt(() -> {
            for (int i = 0; i < 400 && panel.viewport().scaleBarNm(130) != nm; i++) {
                panel.viewport().zoom(panel.viewport().scaleBarNm(130) > nm ? 1.07 : 1 / 1.07);
            }
        });
        assertEquals(nm, panel.viewport().scaleBarNm(130), 1e-9, "could not zoom to a " + nm + " NM bar");
    }

    /** The scale bars of the size checks, in NM, from ring mode to far out. */
    static final double[] BARS_NM = {1, 5, 20, 50, 100, 200, 500};

    @Test
    void markersSquaresTilesBadgesAndTheSelectionRingKeepTheirPixelSizeAtEveryScaleAndWindowSize() throws Exception {
        PortMark port = new PortMark(8, "BND-1", "Bandar Abbas", new GeoPoint(27.1, 56.3));
        VesselMark atSea = new VesselMark(1, "MV-1", "Vessel 1", new GeoPoint(26.0, 53.0), 12, 90, 5000,
                VesselStatus.ON_VOYAGE, VesselState.NORMAL, 7, "Muscat", VoyageStatus.IN_TRANSIT, List.of(), null, true, null);
        show(new MapSnapshot(WATER, List.of(port), List.of(atSea, vesselAtPort(2, port), vesselAtPort(3, port)),
                List.of(), List.of()));
        StringBuilder seen = new StringBuilder();
        int[][] first = null;
        double[] tile = null;
        for (int[] size : new int[][] {{WIDTH, HEIGHT}, {700, 450}}) {
            onEdt(() -> {
                panel.setSize(size[0], size[1]);
                panel.doLayout();
            });
            for (double nm : BARS_NM) {
                zoomToBar(nm);
                String where = size[0] + "x" + size[1] + " at " + nm + " NM";
                onEdt(() -> {
                    panel.viewport().centreOn(atSea.position());
                    panel.selectVessel(1, false);
                });
                BufferedImage image = paintAt(size[0], size[1]);
                Point at = screen(atSea.position());
                int[] marker = extent(image, at, MapStyle.VESSEL_NORMAL.getRGB(), 14);
                int[] ring = extent(image, at, MapStyle.DESTINATION.getRGB(), 20);
                int[] droplet = extent(image, new Point(at.x + 9, at.y - 9), MapStyle.VESSEL_LOW_FUEL.getRGB(), 6);
                onEdt(() -> {
                    panel.selectVessel(2, false);
                    panel.viewport().centreOn(port.location());
                });
                image = paintAt(size[0], size[1]);
                int[] square = extent(image, screen(port.location()), MapStyle.PORT.getRGB(), 6);
                LabelLayout.Box chip = panel.placement().clusters().get(0).layout().portChip();
                int[][] now = {marker, ring, droplet, square};
                seen.append(where).append(": marker ").append(marker[0]).append('x').append(marker[1])
                        .append(", ring ").append(ring[0]).append(", droplet ").append(droplet[0]).append('x')
                        .append(droplet[1]).append(", square ").append(square[0]).append('x').append(square[1])
                        .append(chip == null ? "" : ", tile " + chip.width() + "x" + chip.height()).append('\n');
                if (first == null) {
                    first = now;
                }
                String[] names = {"marker", "selection ring", "droplet badge", "port square"};
                for (int i = 0; i < now.length; i++) {
                    assertNotNull(now[i], where + ": no " + names[i]);
                    assertTrue(Math.abs(now[i][0] - first[i][0]) <= 1 && Math.abs(now[i][1] - first[i][1]) <= 1,
                            where + ": " + names[i] + " " + now[i][0] + "x" + now[i][1] + " instead of " + first[i][0]
                            + "x" + first[i][1] + "\n" + seen);
                }
                assertTrue(marker[0] <= 20 && marker[1] <= 20, where + ": the marker never grows past 20 px");
                if (chip != null) {
                    if (tile == null) {
                        tile = new double[] {chip.width(), chip.height()};
                    }
                    assertEquals(tile[0], chip.width(), 1e-9, where + ": tile width");
                    assertEquals(tile[1], chip.height(), 1e-9, where + ": tile height");
                } else {
                    assertTrue(panel.ringMode(), where + ": only ring mode has no tile");
                }
            }
        }
    }

    // --- selecting ports and restricted areas from the screen (Administrator) ----------------------------

    @Test
    void selectingAPortCentresOnItRingsItAndAlwaysDrawsItsName() throws Exception {
        List<PortMark> ports = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ports.add(new PortMark(20 + i, "P-" + i, "Harbour number " + i, new GeoPoint(26.0 + i * 0.01, 56.0 + i * 0.01)));
        }
        show(new MapSnapshot(WATER, ports, List.of(), List.of(), List.of()));
        onEdt(() -> panel.viewport().zoom(1 / 4.0));
        paint();
        assertTrue(panel.declutteredPortNames());

        assertTrue(panel.selectPort(27));
        BufferedImage image = paint();

        assertEquals(27, panel.getSelectedPortId());
        Point at = screen(ports.get(7).location());
        assertEquals(WIDTH / 2.0, at.x, 1.0, "centred");
        assertEquals(HEIGHT / 2.0, at.y, 1.0, "centred");
        assertTrue(close(MapStyle.DESTINATION.getRGB(), image.getRGB(at.x + (int) MapPainter.PORT_HIGHLIGHT_RADIUS, at.y)),
                "the ring around the square");
        assertTrue(panel.portNameTexts().contains("Harbour number 7"), "its name is drawn although the names are decluttered");
        assertTrue(events.isEmpty(), "the screen asked, so the listeners are not told");
        assertFalse(panel.selectPort(999), "a port the map does not show");
    }

    @Test
    void selectingAZoneZoomsToFitItAndDropsThePortHighlight() throws Exception {
        show(snapshot(List.of()));
        panel.selectPort(MUSCAT.portId());

        assertTrue(panel.selectZone(ZONE.areaId()));
        paint();

        assertEquals(ZONE.areaId(), panel.getSelectedZoneId());
        assertNull(panel.getSelectedPortId());
        MapViewport vp = panel.viewport();
        double left = vp.screenX(56.0);
        double right = vp.screenX(56.8);
        double top = vp.screenY(26.8);
        double bottom = vp.screenY(26.0);
        assertTrue(left >= 0 && right <= WIDTH && top >= 0 && bottom <= HEIGHT, "the whole area is on the screen");
        assertTrue(right - left > WIDTH / 2.0 || bottom - top > HEIGHT / 2.0, "and it fills the map");
        assertFalse(panel.selectZone(999));
    }

    @Test
    void aTinyZoneIsNotZoomedInFurtherThanTheLimit() throws Exception {
        show(new MapSnapshot(WATER, List.of(), List.of(), List.of(), List.of(zone(5, "Buoy", 26.0, 56.0, 26.001, 56.001))));

        assertTrue(panel.selectZone(5));

        assertTrue(panel.viewport().getScale() <= LiveMapPanel.ZONE_FIT_MAX_SCALE + 1e-6);
    }

    @Test
    void selectingAZoneKeepsADrawingInProgress() throws Exception {
        show(snapshot(List.of()));
        List<GeoPoint> corners = List.of(new GeoPoint(25, 55), new GeoPoint(25, 56), new GeoPoint(26, 56));
        onEdt(() -> {
            panel.setMode(MapMode.DRAW_POLYGON);
            panel.setDraftPolygon(corners, false);
            panel.selectZone(ZONE.areaId());
        });

        assertEquals(MapMode.DRAW_POLYGON, panel.getMode());
        assertEquals(corners, panel.getDraftPolygon());
    }

    @Test
    void withPlaceSelectionOnAClickOnAPortOrZoneSelectsItWithoutMovingTheMap() throws Exception {
        show(snapshot(List.of()));
        paint();
        onEdt(() -> panel.setPlaceSelectionEnabled(true));
        GeoPoint centre = panel.viewport().getCenter();

        Point port = screen(MUSCAT.location());
        onEdt(() -> panel.clickAt(port.x + 2, port.y + 1, 1));
        assertEquals(MUSCAT.portId(), panel.getSelectedPortId());

        Point inside = screen(new GeoPoint(26.2, 56.2));
        onEdt(() -> panel.clickAt(inside.x, inside.y, 1));
        assertEquals(ZONE.areaId(), panel.getSelectedZoneId());
        assertNull(panel.getSelectedPortId());

        onEdt(() -> panel.clickAt(5, HEIGHT / 2.0, 1));
        assertNull(panel.getSelectedZoneId(), "a click on nothing clears the highlight");

        assertEquals(List.of("port 7", "zone 1"), events);
        assertEquals(centre, panel.viewport().getCenter(), "the map did not move");
    }

    @Test
    void withoutPlaceSelectionAClickOnAZoneSelectsNothing() throws Exception {
        show(snapshot(List.of()));
        paint();

        Point inside = screen(new GeoPoint(26.2, 56.2));
        onEdt(() -> panel.clickAt(inside.x, inside.y, 1));

        assertNull(panel.getSelectedZoneId());
        assertTrue(events.isEmpty());
    }

    private static ZoneShape zone(int id, String name, double south, double west, double north, double east) {
        return new ZoneShape(id, name, "closed", RiskLevel.HIGH, List.of(new GeoPoint(south, west),
                new GeoPoint(south, east), new GeoPoint(north, east), new GeoPoint(north, west)));
    }

    @Test
    void aPortWithAVesselAtItShowsItsBlackSquareAndItsName() throws Exception {
        PortMark port = new PortMark(8, "BND-1", "Bandar Abbas", new GeoPoint(27.1, 56.3));
        show(new MapSnapshot(WATER, List.of(port), List.of(vesselAtPort(1, port)), List.of(), List.of()));

        BufferedImage image = paint();

        Point at = screen(port.location());
        assertEquals(MapStyle.PORT.getRGB(), image.getRGB(at.x, at.y), "zoomed out the vessel is a tile, the square is free");
        assertEquals(1, panel.portNameBoxes().size(), "the port's name is placed, next to the marker");
    }

    @Test
    void aPortInsideAZoneIsDrawnAboveTheZone() throws Exception {
        PortMark port = new PortMark(8, "BND-1", "Bandar Abbas", new GeoPoint(26.4, 56.4));
        show(new MapSnapshot(WATER, List.of(port), List.of(), List.of(), List.of(ZONE)));

        BufferedImage image = paint();

        Point at = screen(port.location());
        assertEquals(MapStyle.PORT.getRGB(), image.getRGB(at.x, at.y), "the square is drawn after the zone");
        assertEquals(1, panel.portNameBoxes().size());
    }

    @Test
    void everyPortNameIsPlacedEvenWhenPortsAreCloseTogether() throws Exception {
        List<PortMark> ports = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ports.add(new PortMark(20 + i, "P-" + i, "Harbour number " + i, new GeoPoint(26.0 + i * 0.01, 56.0 + i * 0.01)));
        }
        show(new MapSnapshot(WATER, ports, List.of(), List.of(), List.of(ZONE)));

        paint();

        assertEquals(8, panel.portNameBoxes().size());
    }

    @Test
    void zoomedOutBeyondAHundredMileScaleBarCollidingPortNamesAreHiddenAndShownOnHover() throws Exception {
        List<PortMark> ports = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ports.add(new PortMark(20 + i, "P-" + i, "Harbour number " + i, new GeoPoint(26.0 + i * 0.01, 56.0 + i * 0.01)));
        }
        show(new MapSnapshot(WATER, ports, List.of(), List.of(), List.of()));
        paint();
        assertFalse(panel.declutteredPortNames(), "the whole water fits at a 50 NM scale bar");

        onEdt(() -> panel.viewport().zoom(1 / 4.0));
        paint();

        assertTrue(panel.declutteredPortNames());
        List<LabelLayout.Box> names = panel.portNameBoxes();
        assertTrue(names.size() < 8 && !names.isEmpty(), "only the names that fit: " + names.size());
        for (int i = 0; i < names.size(); i++) {
            for (int j = i + 1; j < names.size(); j++) {
                assertFalse(names.get(i).intersects(names.get(j)), "names " + i + " and " + j + " overlap");
            }
        }
        Point at = screen(ports.get(7).location());
        MouseEvent hover = new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0, at.x, at.y, 0, false);
        assertTrue(panel.getToolTipText(hover).startsWith("Harbour number"), "a hidden name is shown on hover");

        onEdt(() -> panel.viewport().zoom(4));
        paint();
        assertEquals(8, panel.portNameBoxes().size(), "closer in every name is drawn again");
    }

    @Test
    void zoneNamesAreWrittenInsideTheirAreasAndNeverAsChips() throws Exception {
        ZoneShape big = zone(1, "Hormuz Red Zone", 25.6, 55.6, 26.9, 57.4);
        ZoneShape tiny = zone(2, "Tiny Zone", 24.00, 52.00, 24.05, 52.05);
        show(new MapSnapshot(WATER, List.of(MUSCAT), List.of(), List.of(), List.of(big, tiny)));
        paint();

        List<LiveMapPanel.ZoneName> names = panel.zoneNames();
        assertEquals(2, names.size(), "the tiny area keeps its name too");
        LiveMapPanel.ZoneName small = names.get(1);
        assertEquals(2, small.zone().areaId());
        assertFalse(small.label().inside(), "centred on the area, reaching past its edge");
        assertEquals(ZoneLabelLayout.FALLBACK_FONT, small.label().fontSize());
        MapViewport view = panel.viewport();
        assertEquals((view.screenX(52.0) + view.screenX(52.05)) / 2, small.label().x(), 1.0);
        LiveMapPanel.ZoneName name = names.get(0);
        assertTrue(name.label().inside());
        assertEquals(1, name.zone().areaId());
        LabelLayout.Box box = name.label().box();
        MapViewport vp = panel.viewport();
        assertTrue(box.x() >= vp.screenX(55.6) && box.x() + box.width() <= vp.screenX(57.4), "inside left to right " + box);
        assertTrue(box.y() >= vp.screenY(26.9) && box.y() + box.height() <= vp.screenY(25.6), "inside top to bottom " + box);
        assertTrue(name.label().fontSize() >= ZoneLabelLayout.MIN_FONT && name.label().fontSize() <= ZoneLabelLayout.MAX_FONT);
        assertTrue(panel.overlayHits().stream().noneMatch(h -> h.overlay() == OverlayState.Overlay.ZONE_LABELS),
                "a zone name is not a clickable chip");
    }

    @Test
    void zoneNamesAreShownUpToAHundredMileScaleBarAndHiddenBeyond() throws Exception {
        show(new MapSnapshot(WATER, List.of(MUSCAT), List.of(), List.of(), List.of(zone(1, "Hormuz Red Zone", 25.6, 55.6, 26.9, 57.4))));
        onEdt(() -> panel.viewport().centreOn(new GeoPoint(26.25, 56.5)));
        for (double nm : new double[] {1, 20, 50, 100}) {
            zoomToBar(nm);
            onEdt(() -> panel.viewport().centreOn(new GeoPoint(26.25, 56.5)));
            assertEquals(1, panel.zoneNames().size(), "shown at " + nm + " NM");
        }
        zoomToBar(200);
        assertTrue(panel.zoneNames().isEmpty(), "hidden at 200 NM");
        Point inside = screen(new GeoPoint(26.25, 56.5));
        MouseEvent hover = new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0, inside.x, inside.y, 0, false);
        assertTrue(panel.getToolTipText(hover).contains("Hormuz Red Zone · High risk"), "the tooltip stays");
    }

    @Test
    void zoneNamesKeepWithinTheirLimitsWhenZoomingAndCanBeSwitchedOffInLayers() throws Exception {
        show(new MapSnapshot(WATER, List.of(MUSCAT), List.of(), List.of(), List.of(zone(1, "Hormuz Red Zone", 25.6, 55.6, 26.9, 57.4))));
        paint();
        float before = panel.zoneNames().get(0).label().fontSize();

        onEdt(() -> {
            panel.viewport().centreOn(new GeoPoint(26.25, 56.5));
            panel.viewport().zoom(4);
        });
        paint();
        assertEquals(ZoneLabelLayout.MAX_FONT, panel.zoneNames().get(0).label().fontSize(), "capped when zoomed in");
        assertTrue(before <= ZoneLabelLayout.MAX_FONT);

        onEdt(() -> panel.viewport().zoom(1 / 40.0));
        paint();
        assertTrue(panel.viewport().scaleBarNm(130) > ZoneLabelLayout.MAX_BAR_NM);
        assertTrue(panel.zoneNames().isEmpty(), "beyond a 100 NM scale bar the names are hidden");

        onEdt(() -> {
            panel.viewport().zoom(40);
            panel.setZoneLabelsShown(false);
        });
        assertTrue(panel.zoneNames().isEmpty(), "switched off in Layers");
        onEdt(() -> panel.setZoneLabelsShown(true));
        assertEquals(1, panel.zoneNames().size());
    }

    @Test
    void theAreaTooltipIsShownAtEveryZoom() throws Exception {
        show(new MapSnapshot(WATER, List.of(MUSCAT), List.of(), List.of(), List.of(ZONE)));
        for (double factor : new double[] {1, 1 / 8.0, 64}) {
            onEdt(() -> panel.viewport().zoom(factor));
            Point inside = screen(new GeoPoint(26.4, 56.4));
            MouseEvent hover = new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0, inside.x, inside.y, 0, false);
            assertTrue(panel.getToolTipText(hover).contains("Red Zone · High risk"), "zoom " + panel.viewport().getScale());
        }
    }

    @Test
    void aNarrowMapKeepsTheWholeTitleAndDropsTheCounts() throws Exception {
        show(snapshot(fleet()));
        onEdt(() -> {
            panel.setTitle("Voyage planner");
            panel.setSize(560, 400);
            panel.doLayout();
        });

        assertEquals("Voyage planner", panel.titleText(), "no \"Voyag...\", the counts go first");

        onEdt(() -> {
            panel.setSize(1280, 800);
            panel.doLayout();
        });

        assertTrue(panel.titleText().contains("15 vessels"), panel.titleText());
    }

    @Test
    void aNewSnapshotMovesTheVesselsWithoutTouchingTheMap() throws Exception {
        show(snapshot(List.of(vessel(1, 25.5, 54.0, VesselState.ROUTE_BLOCKED))));
        paint();
        long viewBefore = panel.viewport().version();

        show(snapshot(List.of(vessel(1, 25.2, 55.0, VesselState.ROUTE_BLOCKED))));
        BufferedImage image = paint();

        assertEquals(viewBefore, panel.viewport().version(), "the map was not dragged, zoomed or resized");
        assertTrue(panel.placementIsCurrent(), "the drawn positions belong to the new snapshot");
        Point now = screen(new GeoPoint(25.2, 55.0));
        assertEquals(now.x, panel.placement().positions().get(1)[0], 1.0);
        assertEquals(MapStyle.VESSEL_BLOCKED.getRGB(), image.getRGB(now.x, now.y), "the vessel is drawn where it is now");
        Point was = screen(new GeoPoint(25.5, 54.0));
        assertTrue(image.getRGB(was.x, was.y) != MapStyle.VESSEL_BLOCKED.getRGB(), "and no longer where it was");
    }

    // --- port clusters ---------------------------------------------------------------------------------

    private static final PortMark BANDAR = new PortMark(8, "BND-1", "Bandar Abbas", new GeoPoint(26.4, 56.4));

    private static List<VesselMark> atBandar(int count) {
        List<VesselMark> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(vesselAtPort(i, BANDAR));
        }
        return list;
    }

    /** Shows the vessels at Bandar Abbas zoomed in so far that they stand on a ring (scale bar 1 NM). */
    private void showAtBandar(int count) throws Exception {
        show(new MapSnapshot(WATER, List.of(BANDAR), atBandar(count), List.of(), List.of()));
        onEdt(() -> panel.zoomToPort(8));
        paint();
        assertTrue(panel.ringMode(), "the scale bar shows 1 NM or less");
    }

    @Test
    void threeVesselsAtAPortStandOnARingAroundIt() throws Exception {
        showAtBandar(3);

        Point port = screen(BANDAR.location());
        for (VesselMark vessel : atBandar(3)) {
            double[] at = panel.placement().positions().get(vessel.vesselId());
            assertEquals(PortClusterLayout.RADIUS_PX, Math.hypot(at[0] - port.x, at[1] - port.y), 1.5,
                    "vessel " + vessel.vesselId() + " is on the ring");
        }
        BufferedImage image = paint();
        assertEquals(MapStyle.PORT.getRGB(), image.getRGB(port.x + 2, port.y + 2), "the port square stays visible");
        assertEquals(1, panel.portNameBoxes().size(), "the port name stays");
    }

    @Test
    void atRingScaleOneVesselStandsNextToThePortNotOnTheSquare() throws Exception {
        showAtBandar(1);

        Point port = screen(BANDAR.location());
        double[] at = panel.placement().positions().get(1);
        assertEquals(PortClusterLayout.RADIUS_PX, Math.hypot(at[0] - port.x, at[1] - port.y), 1.5);
        assertEquals(MapStyle.PORT.getRGB(), paint().getRGB(port.x + 2, port.y + 2), "the square is not covered");
    }

    @Test
    void zoomedOutEveryPortWithVesselsShowsOnlyATileAlsoForOneVessel() throws Exception {
        PortMark doha = new PortMark(9, "DOH-1", "Doha", new GeoPoint(25.3, 51.5));
        List<VesselMark> vessels = new ArrayList<>(atBandar(3));
        vessels.add(vesselAtPort(20, doha));
        show(new MapSnapshot(WATER, List.of(BANDAR, doha), vessels, List.of(), List.of()));
        BufferedImage image = paint();

        assertFalse(panel.ringMode(), "the scale bar shows more than 1 NM");
        assertTrue(panel.placement().positions().isEmpty(), "no vessel marker on top of a port");
        assertTrue(panel.placement().cluster(9).layout().collapsed(), "a single vessel shows a tile");
        assertEquals(1, panel.placement().cluster(9).vessels().size());
        Point square = screen(doha.location());
        assertEquals(MapStyle.PORT.getRGB(), image.getRGB(square.x, square.y));
    }

    @Test
    void portSquaresKeepTheirOriginalSizeWithOrWithoutVessels() throws Exception {
        PortMark empty = new PortMark(9, "DOH-1", "Doha", new GeoPoint(25.3, 51.5));
        show(new MapSnapshot(WATER, List.of(BANDAR, empty), atBandar(3), List.of(), List.of()));
        BufferedImage image = paint();

        for (PortMark port : List.of(BANDAR, empty)) {
            Point at = screen(port.location());
            assertEquals(MapStyle.PORT.getRGB(), image.getRGB(at.x + 2, at.y + 2), port.name());
            assertTrue(image.getRGB(at.x - 7, at.y - 7) != MapStyle.PORT.getRGB(), port.name() + " is 8 px, not larger");
        }
    }

    @Test
    void clickingASingleVesselTileSelectsItAndDoubleClickZoomsToThePort() throws Exception {
        PortMark doha = new PortMark(9, "DOH-1", "Doha", new GeoPoint(25.3, 51.5));
        show(new MapSnapshot(WATER, List.of(BANDAR, doha), List.of(vesselAtPort(20, doha)), List.of(), List.of()));
        paint();
        LabelLayout.Box tile = panel.placement().cluster(9).layout().portChip();

        onEdt(() -> panel.clickAt(tile.x() + 5, tile.y() + 5, 1));

        assertEquals(20, panel.getSelectedVessel().vesselId(), "the info card opens for that vessel");
        assertNull(panel.openListPortId());
        assertTrue(panel.placement().positions().isEmpty(), "in tile mode the selected vessel is not drawn");

        onEdt(() -> panel.clickAt(tile.x() + 5, tile.y() + 5, 2));
        paint();

        assertTrue(panel.ringMode(), "double-click zooms to the 1 NM scale");
        Point port = screen(doha.location());
        assertTrue(Math.abs(port.x - WIDTH / 2) < 3, "centred on the port");
        assertNotNull(panel.placement().positions().get(20), "now the vessel stands next to its port");
    }

    @Test
    void aClickOnTheMapOutsideTheListClosesIt() throws Exception {
        show(new MapSnapshot(WATER, List.of(BANDAR), atBandar(4), List.of(), List.of()));
        paint();
        LabelLayout.Box tile = panel.placement().cluster(8).layout().portChip();
        onEdt(() -> panel.clickAt(tile.x() + 5, tile.y() + 5, 1));
        assertEquals(8, panel.openListPortId());

        onEdt(() -> panel.clickAt(40, HEIGHT - 200, 1));

        assertNull(panel.openListPortId());
        assertFalse(panel.portList().isVisible(), "the list disappears completely");
    }

    @Test
    void zoomToPortFromTheListShowsTheRing() throws Exception {
        show(new MapSnapshot(WATER, List.of(BANDAR), atBandar(4), List.of(), List.of()));
        paint();
        assertTrue(panel.openPortList(8));

        onEdt(() -> panel.portList().zoomButton().doClick());
        paint();

        assertTrue(panel.ringMode());
        assertEquals(4, atBandar(4).stream().filter(v -> panel.placement().positions().containsKey(v.vesselId())).count());
    }

    @Test
    void tenVesselsShowSixOnTheRingAndAPlusFourChipThatOpensTheList() throws Exception {
        showAtBandar(10);

        PortClusters.PortCluster cluster = panel.placement().cluster(8);
        assertEquals(4, cluster.layout().hidden());
        LabelLayout.Box chip = cluster.layout().overflowChip();
        assertEquals(6, atBandar(10).stream().filter(v -> panel.placement().positions().containsKey(v.vesselId())).count());

        onEdt(() -> panel.clickAt(chip.x() + chip.width() / 2, chip.y() + chip.height() / 2, 1));

        assertEquals(8, panel.openListPortId());
        assertTrue(panel.portList().isVisible());
        assertEquals("Bandar Abbas · 10 vessels", panel.portList().headerText());

        onEdt(() -> panel.clickAt(chip.x() + chip.width() / 2, chip.y() + chip.height() / 2, 1));
        assertNull(panel.openListPortId(), "the chip toggles the list closed");
    }

    @Test
    void escapeClosesTheListBeforeAnythingElse() throws Exception {
        showAtBandar(10);
        LabelLayout.Box chip = panel.placement().cluster(8).layout().overflowChip();
        onEdt(() -> panel.clickAt(chip.x() + 5, chip.y() + 5, 1));
        onEdt(() -> panel.pressKey(java.awt.event.KeyEvent.VK_ESCAPE));

        assertNull(panel.openListPortId());
        assertFalse(panel.portList().isVisible());
    }

    @Test
    void aVesselSelectedFromOutsideThatWasInTheOverflowIsDrawnOnTheRing() throws Exception {
        showAtBandar(10);
        int hidden = atBandar(10).stream().filter(v -> !panel.placement().positions().containsKey(v.vesselId()))
                .findFirst().orElseThrow().vesselId();

        onEdt(() -> panel.selectVessel(hidden, true));
        paint();

        assertNotNull(panel.placement().positions().get(hidden), "the selected vessel is always drawn");
        Point port = screen(BANDAR.location());
        Point centre = new Point(WIDTH / 2, (HEIGHT - 46) / 2 + 46);
        assertTrue(Math.hypot(port.x - centre.x, port.y - centre.y) < 60, "the map is centred on its port");
        assertEquals(hidden, panel.getSelectedVessel().vesselId());
    }

    @Test
    void clickingAVesselOnTheRingSelectsIt() throws Exception {
        showAtBandar(4);
        double[] at = panel.placement().positions().get(3);

        onEdt(() -> panel.clickAt(at[0], at[1], 1));

        assertEquals(3, panel.getSelectedVessel().vesselId());
    }

    @Test
    void aPortWithFortyVesselsPaintsSmoothly() throws Exception {
        showAtBandar(40);
        onEdt(() -> panel.selectVessel(33, false));
        paint();

        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            paint();
        }
        long millis = (System.nanoTime() - start) / 20_000_000;

        assertTrue(millis < 100, "a paint took " + millis + " ms");
        assertEquals(34, panel.placement().cluster(8).layout().hidden());
    }

    private static LabelLayout.Box box(java.awt.geom.Rectangle2D r) {
        return new LabelLayout.Box(r.getX(), r.getY(), r.getWidth(), r.getHeight());
    }

    @Test
    void theLegendIsOpaqueSoNothingShowsThroughIt() {
        assertEquals(255, MapStyle.PANEL.getAlpha());
    }

    /** Whether two colours differ by at most 30 in each channel (anti-aliased grid lines blend in). */
    private static boolean close(int expected, int actual) {
        for (int shift = 0; shift <= 16; shift += 8) {
            if (Math.abs(((expected >> shift) & 0xFF) - ((actual >> shift) & 0xFF)) > 30) {
                return false;
            }
        }
        return true;
    }

    @Test
    void tooltipNamesTheAreaAndItsRiskLevel() throws Exception {
        show(snapshot(List.of()));
        Point inside = screen(new GeoPoint(26.4, 56.4));
        MouseEvent hover = new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0, inside.x, inside.y, 0, false);

        assertEquals("<html><div><b>Red Zone · High risk</b><br>Strait closed</div></html>", panel.getToolTipText(hover));
    }

    @Test
    void inactiveAreasAreOutlinedWithoutFillAndNamedInTheTooltip() throws Exception {
        ZoneShape patrol = new ZoneShape(2, "Patrol", null, RiskLevel.MEDIUM, List.of(new GeoPoint(24.9, 55.5),
                new GeoPoint(24.9, 56.1), new GeoPoint(25.5, 56.1), new GeoPoint(25.5, 55.5)));
        show(new MapSnapshot(WATER, List.of(MUSCAT), List.of(), List.of(), List.of(ZONE), List.of(patrol)));

        BufferedImage image = paint();

        // Near a corner: the middle has the area's name written in it.
        Point inside = screen(new GeoPoint(24.98, 55.58));
        assertEquals(MapStyle.WATER.getRGB(), image.getRGB(inside.x, inside.y), "no fill: it does not block routes");
        MouseEvent hover = new MouseEvent(panel, MouseEvent.MOUSE_MOVED, 0, 0, inside.x, inside.y, 0, false);
        assertEquals("<html><div><b>Patrol · inactive</b><br>Medium risk</div></html>", panel.getToolTipText(hover));
    }

    @Test
    void theLegendExplainsInactiveAreasOnlyWhenThereAreSome() {
        assertEquals(MapStyle.LEGEND, MapStyle.legend(false));
        List<MapStyle.LegendItem> withInactive = MapStyle.legend(true);
        assertEquals(MapStyle.LEGEND.size() + 1, withInactive.size());
        assertTrue(withInactive.contains(MapStyle.INACTIVE_LEGEND_ITEM));
    }

    @Test
    void selectingAVesselFromTheScreenRingsCentresAndKeepsTheZoomWithoutTellingTheListeners() throws Exception {
        show(snapshot(List.of(vessel(1, 26.0, 52.0, VesselState.NORMAL), vessel(2, 25.0, 57.0, VesselState.NORMAL))));
        double scale = panel.viewport().getScale();
        events.clear();
        boolean[] done = new boolean[1];

        onEdt(() -> done[0] = panel.selectVessel(2, true));

        assertTrue(done[0]);
        assertEquals(2, panel.getSelectedVessel().vesselId());
        assertEquals(WIDTH / 2.0, panel.viewport().screenX(57.0), 1.0);
        assertEquals(HEIGHT / 2.0, panel.viewport().screenY(25.0), 1.0);
        assertEquals(scale, panel.viewport().getScale(), 1e-9);
        assertTrue(events.isEmpty(), "no listener call, so a list and the map cannot select each other in a loop");
    }

    @Test
    void aVesselTheMapDoesNotShowIsNotSelected() throws Exception {
        show(snapshot(List.of(vessel(1, 26.0, 52.0, VesselState.NORMAL))));
        boolean[] done = {true};

        onEdt(() -> done[0] = panel.selectVessel(99, true));

        assertTrue(!done[0]);
        assertEquals(null, panel.getSelectedVessel());
    }

    @Test
    void listenersReceiveEveryShownSnapshot() throws Exception {
        MapSnapshot first = snapshot(List.of(vessel(1, 26.0, 52.0, VesselState.NORMAL)));
        MapSnapshot second = snapshot(List.of(vessel(1, 26.1, 52.1, VesselState.LOW_FUEL)));
        show(first);
        show(second);
        assertEquals(List.of(first, second), loadedSnapshots);
    }

    @Test
    void emptySystemShowsAPlainMessage() throws Exception {
        show(MapSnapshot.empty());
        assertEquals(LiveMapPanel.NO_DATA_MESSAGE, panel.message());
        paint();
    }

    // --- NFR-02 --------------------------------------------------------------------------------------

    @Test
    void paintingFifteenVesselsOnTheCachedBackgroundIsFast() throws Exception {
        show(snapshot(fleet()));
        paint();
        int builds = panel.backgroundBuilds();

        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            paint();
        }
        long averageMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) / 20;

        assertEquals(builds, panel.backgroundBuilds(), "the background is drawn once and reused");
        assertTrue(averageMs < 100, "one frame took " + averageMs + " ms on average; NFR-02 allows 1 s per change");
    }

    @Test
    void refreshAfterAnEventRepaintsOnlyTheChangedVessels() throws Exception {
        List<Rectangle> repaints = Collections.synchronizedList(new ArrayList<>());
        onEdt(() -> {
            panel = new LiveMapPanel(source, null) {
                private static final long serialVersionUID = 1L;

                @Override
                public void repaint(long tm, int x, int y, int width, int height) {
                    repaints.add(new Rectangle(x, y, width, height));
                }
            };
            panel.setSize(WIDTH, HEIGHT);
            panel.doLayout();
        });
        List<VesselMark> before = fleet();
        onEdt(() -> panel.apply(snapshot(before), MapLabels.bundled()));
        paint();
        List<VesselMark> after = new ArrayList<>(before);
        VesselMark moved = before.get(7);
        after.set(7, vessel(moved.vesselId(), moved.position().lat() + 0.05, moved.position().lng() + 0.05,
                moved.state()));
        data.set(snapshot(after));
        repaints.clear();
        CountDownLatch loaded = awaitLoad();

        Thread clock = new Thread(() -> panel.onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, "MV-8")));
        clock.start();
        assertTrue(loaded.await(5, TimeUnit.SECONDS), "the event led to a reload");

        assertFalse(repaints.isEmpty());
        Rectangle area = new Rectangle(screen(moved.position()));
        area.add(screen(after.get(7).position()));
        area.grow(40, 40);
        for (Rectangle r : repaints) {
            assertTrue(area.contains(r), r + " lies outside the moved vessel's area " + area);
        }
        Point untouched = screen(before.get(0).position());
        assertTrue(repaints.stream().noneMatch(r -> r.contains(untouched)), "other vessels are not repainted");
    }

    // --- events and loading -----------------------------------------------------------------------------

    @Test
    void panelSubscribesWhenShownAndUnsubscribesWhenRemoved() throws Exception {
        RecordingPublisher publisher = new RecordingPublisher();
        onEdt(() -> {
            panel = new LiveMapPanel(source, publisher);
            panel.setSize(WIDTH, HEIGHT);
        });
        CountDownLatch first = awaitLoad();

        onEdt(panel::addNotify);
        assertTrue(publisher.listeners.contains(panel));
        assertTrue(first.await(5, TimeUnit.SECONDS), "shown map loads its data");

        onEdt(panel::removeNotify);
        assertFalse(publisher.listeners.contains(panel));
        int loadsBefore = loads.get();
        publisher.publish(new FleetEvent(FleetEventType.VESSEL_MOVED, "MV-1"));
        Thread.sleep(LiveMapPanel.REFRESH_DELAY_MS * 3L);
        onEdt(() -> { });
        assertEquals(loadsBefore, loads.get(), "a removed map no longer reloads");
    }

    @Test
    void chatMessagesDoNotReloadTheMap() throws Exception {
        panel.onEvent(new FleetEvent(FleetEventType.CHAT_MESSAGE, "hello"));
        Thread.sleep(LiveMapPanel.REFRESH_DELAY_MS * 3L);
        onEdt(() -> { });
        assertEquals(0, loads.get());
    }

    @Test
    void burstOfEventsLeadsToFewLoads() throws Exception {
        data.set(snapshot(fleet()));
        CountDownLatch loaded = awaitLoad();
        for (int i = 0; i < 15; i++) {
            panel.onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, "MV-" + i));
        }
        assertTrue(loaded.await(5, TimeUnit.SECONDS));
        Thread.sleep(LiveMapPanel.REFRESH_DELAY_MS * 2L);
        onEdt(() -> { });
        assertTrue(loads.get() <= 2, "15 events gave " + loads.get() + " loads");
        assertEquals(15, panel.getSnapshot().vessels().size());
    }

    @Test
    void loadErrorKeepsThePictureAndShowsAPlainMessage() throws Exception {
        show(snapshot(fleet()));
        failure.set(new FleetOpsException("The database is not reachable."));
        CountDownLatch loaded = awaitLoad();

        onEdt(panel::refresh);

        assertTrue(loaded.await(5, TimeUnit.SECONDS));
        assertEquals(15, panel.getSnapshot().vessels().size());
        assertTrue(panel.message().startsWith("The map could not be loaded."), panel.message());
        paint();
    }

    @Test
    void removedSelectedVesselClearsTheSelection() throws Exception {
        show(snapshot(List.of(vessel(1, 25.5, 54.0, VesselState.NORMAL))));
        Point p = screen(new GeoPoint(25.5, 54.0));
        onEdt(() -> panel.clickAt(p.x, p.y, 1));

        show(snapshot(List.of()));

        assertNull(panel.getSelectedVessel());
        assertEquals(List.of("selected 1", "deselected"), events);
    }

    /** Remembers who is subscribed. */
    private static final class RecordingPublisher extends FleetEventPublisher {
        final List<FleetEventListener> listeners = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void subscribe(FleetEventListener listener) {
            listeners.add(listener);
            super.subscribe(listener);
        }

        @Override
        public void unsubscribe(FleetEventListener listener) {
            listeners.remove(listener);
            super.unsubscribe(listener);
        }
    }
}
