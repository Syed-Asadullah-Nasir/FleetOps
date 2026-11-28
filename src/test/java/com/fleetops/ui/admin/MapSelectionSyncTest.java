package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.RestrictedAreaService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import com.fleetops.ui.map.MapMode;
import java.awt.Point;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Selecting a row in the Administrator's Fleet, Ports and Restricted Areas tabs selects it on the shared map,
 * and a click on the map selects the row without moving the map. Selection only; nothing is saved.
 */
@Tag("ui")
class MapSelectionSyncTest {

    private static final List<GeoPoint> WATER = List.of(new GeoPoint(29.8, 48.6), new GeoPoint(26.3, 55.0),
            new GeoPoint(25.0, 60.0), new GeoPoint(22.5, 60.0), new GeoPoint(24.8, 53.0), new GeoPoint(29.5, 48.3));
    private static final PortMark MUSCAT = new PortMark(7, "MCT-1", "Muscat", new GeoPoint(23.6, 58.6));
    private static final PortMark DOHA = new PortMark(8, "DOH-1", "Doha", new GeoPoint(25.3, 51.5));
    private static final List<GeoPoint> SQUARE =
            List.of(new GeoPoint(26.0, 56.0), new GeoPoint(26.0, 56.8), new GeoPoint(26.8, 56.8), new GeoPoint(26.8, 56.0));
    private static final ZoneShape RED = new ZoneShape(4, "Red Zone", "closed", RiskLevel.HIGH, SQUARE);

    private LiveMapPanel map;
    private MapHost host;

    private static VesselMark mark(int id, double lat, double lng) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, new GeoPoint(lat, lng), 12, 90, 5000, VesselStatus.ON_VOYAGE,
                MapSnapshot.VesselState.NORMAL, null, null, null, List.of(), null, false, null);
    }

    @BeforeEach
    void loadTheMap() throws Exception {
        MapSnapshot snapshot = new MapSnapshot(WATER, List.of(MUSCAT, DOHA), List.of(mark(1, 26.0, 53.0),
                mark(2, 24.0, 58.0)), List.of(), List.of(RED));
        SwingUtilities.invokeAndWait(() -> {
            map = new LiveMapPanel(() -> snapshot, null);
            map.setPlaceSelectionEnabled(true);
            map.setSize(900, 600);
            host = new MapHost(map);
            map.refresh();
        });
        Ui.waitFor(() -> map.getSnapshot().vessel(2) != null);
    }

    private GeoPoint centre() {
        return map.toGeoPoint(new Point(450, 300));
    }

    private static void assertNear(GeoPoint expected, GeoPoint actual) {
        assertEquals(expected.lat(), actual.lat(), 0.05, "lat of " + actual);
        assertEquals(expected.lng(), actual.lng(), 0.05, "lng of " + actual);
    }

    private static Vessel vessel(int id) {
        Vessel v = new Vessel("MV-" + id, "Vessel " + id, "Oil", 1000, 500, 1, 12, new GeoPoint(25, 55));
        v.setVesselId(id);
        v.setStatus(VesselStatus.ON_VOYAGE);
        return v;
    }

    @Test
    void aFleetRowSelectsTheVesselOnTheMapAndAMapClickSelectsTheRowWithoutMoving() throws Exception {
        VesselService vessels = mock(VesselService.class);
        when(vessels.searchVessels(any(), any(), any())).thenReturn(List.of(vessel(1), vessel(2)));
        FleetTab[] tab = new FleetTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new FleetTab(vessels, host);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> tab[0].table().setRowSelectionInterval(1, 1));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(2, map.getSelectedVessel().vesselId());
            assertNear(new GeoPoint(24.0, 58.0), centre());
        });

        SwingUtilities.invokeAndWait(() -> {
            GeoPoint before = centre();
            tab[0].vesselSelected(map.getSnapshot().vessel(1));
            assertEquals(0, tab[0].table().getSelectedRow(), "the map click selected the row");
            assertNear(before, centre());
        });
    }

    @Test
    void aFleetRowDoesNotMoveTheMapWhilePickingAPosition() throws Exception {
        VesselService vessels = mock(VesselService.class);
        when(vessels.searchVessels(any(), any(), any())).thenReturn(List.of(vessel(1), vessel(2)));
        FleetTab[] tab = new FleetTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new FleetTab(vessels, host);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            map.setMode(MapMode.PICK_POINT);
            GeoPoint before = centre();
            tab[0].table().setRowSelectionInterval(1, 1);
            assertNull(map.getSelectedVessel());
            assertNear(before, centre());
        });
    }

    @Test
    void aPortRowRingsThePortAndAMapClickOnAPortSelectsItsRow() throws Exception {
        PortService ports = mock(PortService.class);
        Port muscat = new Port("MCT-1", "Muscat", "Oman", MUSCAT.location());
        muscat.setPortId(7);
        Port doha = new Port("DOH-1", "Doha", "Qatar", DOHA.location());
        doha.setPortId(8);
        when(ports.listPorts()).thenReturn(List.of(muscat, doha));
        PortsTab[] tab = new PortsTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new PortsTab(ports, host);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> tab[0].table().setRowSelectionInterval(0, 0));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(7, map.getSelectedPortId());
            assertNear(MUSCAT.location(), centre());
        });

        SwingUtilities.invokeAndWait(() -> {
            GeoPoint before = centre();
            tab[0].portSelected(DOHA);
            assertEquals(1, tab[0].table().getSelectedRow());
            assertNear(before, centre());
        });
    }

    @Test
    void anAreaRowHighlightsAndFitsTheAreaButNotWhileDrawing() throws Exception {
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea red = new RestrictedArea("Red Zone", "closed", RiskLevel.HIGH, null, SQUARE);
        red.setAreaId(4);
        when(areas.listAreas()).thenReturn(List.of(red));
        AreasTab[] tab = new AreasTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new AreasTab(areas, host);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> tab[0].table().setRowSelectionInterval(0, 0));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(4, map.getSelectedZoneId());
            assertNear(new GeoPoint(26.4, 56.4), centre());
        });

        SwingUtilities.invokeAndWait(() -> {
            tab[0].drawRestrictedArea();
            assertNull(map.getSelectedZoneId(), "the drawing replaces the highlight");
            map.setDraftPolygon(SQUARE, false);
            GeoPoint before = centre();
            tab[0].zoneSelected(RED);
            assertEquals(MapMode.DRAW_POLYGON, map.getMode());
            assertEquals(SQUARE, map.getDraftPolygon(), "the drawing is kept");
            assertEquals(-1, tab[0].table().getSelectedRow(), "a click on an area while drawing selects nothing");
            assertNear(before, centre());
        });
    }

    @Test
    void afterAChangeTheAreaIsFittedAgainWithItsSavedShape() throws Exception {
        List<GeoPoint> moved = List.of(new GeoPoint(24.0, 58.0), new GeoPoint(24.0, 58.8), new GeoPoint(24.8, 58.8),
                new GeoPoint(24.8, 58.0));
        java.util.concurrent.atomic.AtomicReference<MapSnapshot> data = new java.util.concurrent.atomic.AtomicReference<>(
                new MapSnapshot(WATER, List.of(), List.of(), List.of(), List.of(RED)));
        RestrictedAreaService areas = mock(RestrictedAreaService.class);
        RestrictedArea red = new RestrictedArea("Red Zone", "closed", RiskLevel.HIGH, null, SQUARE);
        red.setAreaId(4);
        when(areas.listAreas()).thenReturn(List.of(red));
        LiveMapPanel[] own = new LiveMapPanel[1];
        AreasTab[] tab = new AreasTab[1];
        SwingUtilities.invokeAndWait(() -> {
            own[0] = new LiveMapPanel(data::get, null);
            own[0].setSize(900, 600);
            tab[0] = new AreasTab(areas, new MapHost(own[0]));
            tab[0].shown();
            own[0].refresh();
        });
        Ui.waitFor(() -> own[0].getSnapshot().zones().size() == 1 && tab[0].table().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> tab[0].table().setRowSelectionInterval(0, 0));
        SwingUtilities.invokeAndWait(() -> assertNear(new GeoPoint(26.4, 56.4), own[0].toGeoPoint(new Point(450, 300))));

        // The area was saved with another shape (for example merged): the map loads it and fits it again.
        data.set(new MapSnapshot(WATER, List.of(), List.of(), List.of(),
                List.of(new ZoneShape(4, "Red Zone", "closed", RiskLevel.HIGH, moved))));
        SwingUtilities.invokeAndWait(() -> tab[0].afterChangeForTest());

        Ui.waitFor(() -> {
            GeoPoint centre = own[0].toGeoPoint(new Point(450, 300));
            return Math.abs(centre.lat() - 24.4) < 0.05 && Math.abs(centre.lng() - 58.4) < 0.05;
        });
    }
}
