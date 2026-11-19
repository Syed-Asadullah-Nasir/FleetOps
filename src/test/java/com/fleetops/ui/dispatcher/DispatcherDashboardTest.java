package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.SimulationService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class DispatcherDashboardTest {

    private final VoyageService voyages = mock(VoyageService.class);
    private final VesselService vessels = mock(VesselService.class);
    private final PortService ports = mock(PortService.class);
    private final AlertService alerts = mock(AlertService.class);
    private final SimulationService simulation = mock(SimulationService.class);
    private final MapService map = mock(MapService.class);
    private final ReportService reports = mock(ReportService.class);
    private final Voyage held = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);

    private DispatcherDashboard create() throws Exception {
        when(map.snapshot()).thenReturn(MapSnapshot.empty());
        when(simulation.getSpeed()).thenReturn(SimulationService.DEFAULT_SPEED);
        when(voyages.listVoyages()).thenReturn(List.of(held));
        when(voyages.voyagesToRecheck()).thenReturn(List.of(held));
        when(voyages.recommendDiversion(anyInt())).thenReturn(new DiversionRecommendation(
                DiversionRecommendation.Situation.NOTHING_REACHABLE, List.of(), 0, "Only hold."));
        DispatcherServices services = new DispatcherServices(voyages, vessels, ports, alerts, simulation, map, reports,
                new FleetEventPublisher());
        DispatcherDashboard[] screen = new DispatcherDashboard[1];
        SwingUtilities.invokeAndWait(() -> screen[0] = new DispatcherDashboard(services));
        return screen[0];
    }

    @Test
    void theScreenHasTheDashboardVoyagesAndReportsTabs() throws Exception {
        DispatcherDashboard screen = create();

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(3, screen.tabs().getTabCount());
            assertEquals(DispatcherDashboard.DASHBOARD, screen.tabs().getTitleAt(0));
            assertEquals(DispatcherDashboard.VOYAGES, screen.tabs().getTitleAt(1));
            assertEquals(DispatcherDashboard.REPORTS, screen.tabs().getTitleAt(2));
        });
    }

    @Test
    void heldOrBlockedVoyagesAreOfferedForARecalculationWhenTheScreenOpens() throws Exception {
        DispatcherDashboard screen = create();

        Ui.waitFor(() -> screen.recheck().isVisible());
        assertEquals(DispatcherText.recheck(List.of(held)), screen.recheck().text());
    }

    @Test
    void anAlertAboutAVoyageOpensTheVoyageInThePlanner() throws Exception {
        DispatcherDashboard screen = create();
        Alert alert = new Alert(AlertType.NO_ROUTE, AlertSeverity.CRITICAL, "No route", held.getVessel());
        alert.setVoyage(held);

        SwingUtilities.invokeAndWait(() -> screen.openAlert(alert));

        SwingUtilities.invokeAndWait(() -> assertEquals(DispatcherDashboard.VOYAGES,
                screen.tabs().getTitleAt(screen.tabs().getSelectedIndex())));
    }

    @Test
    void theClockIsControlledFromTheDashboard() throws Exception {
        DispatcherDashboard screen = create();
        SwingUtilities.invokeAndWait(screen::openPlanner);

        SwingUtilities.invokeAndWait(screen::controlClock);

        SwingUtilities.invokeAndWait(() -> assertEquals(DispatcherDashboard.DASHBOARD,
                screen.tabs().getTitleAt(screen.tabs().getSelectedIndex())));
        org.mockito.Mockito.verify(simulation, org.mockito.Mockito.timeout(2000)).start();
    }
}
