package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.DOHA;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.MUSCAT;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.PortService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoyagePlannerPanelTest {

    private final VoyageService voyages = mock(VoyageService.class);
    private final VesselService vessels = mock(VesselService.class);
    private final PortService ports = mock(PortService.class);
    private final Vessel cygnus = vessel(3);
    private final List<Voyage> stored = new ArrayList<>();
    private VoyagePlannerPanel panel;

    @BeforeEach
    void setUp() throws Exception {
        Vessel retired = vessel(4);
        retired.setStatus(VesselStatus.RETIRED);
        Port closed = DispatcherFixtures.port(9, "Closed", 26, 50);
        closed.setActive(false);
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(cygnus, retired));
        when(ports.listPorts()).thenReturn(List.of(DOHA, MUSCAT, closed));
        when(voyages.listVoyages()).thenAnswer(call -> List.copyOf(stored));
        when(voyages.recommendDiversion(anyInt())).thenReturn(new DiversionRecommendation(
                DiversionRecommendation.Situation.NOTHING_REACHABLE, List.of(), 0, "Only hold."));
        SwingUtilities.invokeAndWait(() -> {
            MapHost host = new MapHost(new LiveMapPanel(MapSnapshot::empty, null));
            panel = new VoyagePlannerPanel(voyages, vessels, ports, host, null);
            panel.shown();
        });
        Ui.waitFor(() -> panel.vesselCombo().getItemCount() > 0);
    }

    @Test
    void theFormOffersUsableVesselsTheCurrentPositionAndActivePorts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(1, panel.vesselCombo().getItemCount(), "a retired vessel is not offered (FR-24)");
            assertEquals(3, panel.originCombo().getItemCount(), "current position and two active ports (FR-23)");
            assertEquals("Current position of the vessel", panel.originCombo().getItemAt(0));
            assertEquals(2, panel.destCombo().getItemCount());
        });
    }

    @Test
    void calculatingFromTheCurrentPositionPlansTheVoyageAndSelectsIt() throws Exception {
        Voyage planned = voyage(12, cygnus, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        planned.setRouteMessage("Route found: 322 NM.");
        when(voyages.planVoyage(3, 0, MUSCAT.getPortId(), LocalDateTime.of(2026, 12, 1, 8, 0))).thenAnswer(call -> {
            stored.add(planned);
            return planned;
        });

        SwingUtilities.invokeAndWait(() -> {
            panel.originCombo().setSelectedIndex(0);
            panel.destCombo().setSelectedItem(MUSCAT);
            panel.departureField().setText("2026-12-01 08:00");
            panel.onCalculate();
        });

        verify(voyages, timeout(2000)).planVoyage(3, 0, MUSCAT.getPortId(), LocalDateTime.of(2026, 12, 1, 8, 0));
        Ui.waitFor(() -> panel.detail().voyage() != null && panel.detail().voyage().getVoyageId() == 12);
        assertEquals("Route found: 322 NM.", panel.detail().message());
    }

    @Test
    void aClickOnTheMapChoosesTheNearestPort() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            panel.startPicking(false);
            panel.pointPicked(new GeoPoint(23.5, 58.0));
            assertSame(MUSCAT, panel.destCombo().getSelectedItem());
            panel.startPicking(true);
            panel.pointPicked(new GeoPoint(25.0, 51.8));
            assertSame(DOHA, panel.originCombo().getSelectedItem());
        });
    }

    @Test
    void editingAPlannedVoyageSavesItThroughTheService() throws Exception {
        Voyage planned = voyage(12, cygnus, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        stored.add(planned);
        when(voyages.editVoyage(12, DOHA.getPortId(), MUSCAT.getPortId(), LocalDateTime.of(2026, 12, 2, 9, 30)))
                .thenReturn(planned);
        SwingUtilities.invokeAndWait(() -> panel.openVoyage(12));
        Ui.waitFor(() -> panel.detail().voyage() != null);

        SwingUtilities.invokeAndWait(() -> {
            panel.detail().edit();
            panel.departureField().setText("2026-12-02 09:30");
            panel.onCalculate();
        });

        verify(voyages, timeout(2000)).editVoyage(12, DOHA.getPortId(), MUSCAT.getPortId(),
                LocalDateTime.of(2026, 12, 2, 9, 30));
    }
}
