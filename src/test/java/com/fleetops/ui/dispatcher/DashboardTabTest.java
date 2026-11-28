package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.voyage.SimulationService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class DashboardTabTest {

    private final AlertService alerts = mock(AlertService.class);
    private final SimulationService simulation = mock(SimulationService.class);
    private final List<Alert> opened = new ArrayList<>();
    private final List<Integer> openedVessels = new ArrayList<>();

    private static VesselMark vessel(int id, String destination, VesselState state) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, new GeoPoint(26, 52), 12, 90, 7200, VesselStatus.ON_VOYAGE,
                state, destination == null ? null : 7, destination, destination == null ? null : VoyageStatus.IN_TRANSIT,
                List.of());
    }

    private static VesselMark atBandarAbbas(VesselMark v) {
        MapSnapshot.PortMark port = new MapSnapshot.PortMark(8, "BND-1", "Bandar Abbas", new GeoPoint(26.62, 56.11));
        return new VesselMark(v.vesselId(), v.code(), v.name(), port.location(), v.speedKnots(), v.heading(), v.fuelT(),
                v.status(), v.state(), v.destinationPortId(), v.destination(), v.voyageStatus(), v.alerts(), port);
    }

    private DashboardTab create() throws Exception {
        when(simulation.getSpeed()).thenReturn(SimulationService.DEFAULT_SPEED);
        DashboardTab[] tab = new DashboardTab[1];
        SwingUtilities.invokeAndWait(() -> {
            MapHost host = new MapHost(new LiveMapPanel(MapSnapshot::empty, null));
            tab[0] = new DashboardTab(alerts, simulation, host, null, opened::add, openedVessels::add);
        });
        return tab[0];
    }

    @Test
    void theFleetTableShowsEachVesselWithDestinationFuelAndStatus() throws Exception {
        DashboardTab tab = create();
        MapSnapshot snapshot = new MapSnapshot(List.of(), List.of(),
                List.of(vessel(1, "Muscat", VesselState.ROUTE_BLOCKED), atBandarAbbas(vessel(2, null, VesselState.NORMAL))),
                List.of(),
                List.of());

        SwingUtilities.invokeAndWait(() -> tab.snapshotLoaded(snapshot));

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(2, tab.fleetTable().getRowCount());
            assertEquals("MV-1 Vessel 1", tab.fleetTable().getValueAt(0, 0));
            assertEquals("At sea", tab.fleetTable().getValueAt(0, 1));
            assertEquals("At port Bandar Abbas", tab.fleetTable().getValueAt(1, 1));
            assertEquals("Muscat", tab.fleetTable().getValueAt(0, 2));
            assertEquals("7,200 t", tab.fleetTable().getValueAt(0, 3));
            assertEquals("On voyage", tab.fleetTable().getValueAt(0, 4));
            assertEquals(VesselState.ROUTE_BLOCKED, tab.fleetTable().getValueAt(0, 5));
            assertEquals("-", tab.fleetTable().getValueAt(1, 2));
        });
    }

    @Test
    void theActiveAlertsAreLoadedWhenTheTabIsShown() throws Exception {
        Vessel vessel = new Vessel("MV-3", "Cygnus", "LNG", 9000, 7200, 0.5, 16, new GeoPoint(25.7, 53.0));
        Alert alert = new Alert(AlertType.NO_ROUTE, AlertSeverity.CRITICAL, "No route", vessel);
        alert.setCreatedAt(LocalDateTime.of(2026, 11, 8, 12, 0));
        when(alerts.listAlerts(null, null, null, null)).thenReturn(List.of(alert));
        DashboardTab tab = create();

        SwingUtilities.invokeAndWait(tab::shown);

        Ui.waitFor(() -> tab.alertTable().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("CRITICAL", tab.alertTable().getValueAt(0, 0));
            assertEquals("No route – MV-3 Cygnus", tab.alertTable().getValueAt(0, 1));
            assertEquals("08 Nov, 12:00", tab.alertTable().getValueAt(0, 2));
        });
    }
}
