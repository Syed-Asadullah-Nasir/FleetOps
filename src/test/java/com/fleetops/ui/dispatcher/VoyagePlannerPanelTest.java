package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.DOHA;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.MUSCAT;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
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
        Ui.waitFor(() -> panel.originCombo().getItemCount() > 0);
    }

    @Test
    void theFormOffersUsableVesselsTheCurrentPositionAndActivePorts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(1, panel.vesselCombo().getItemCount(), "a retired vessel is not offered (FR-24)");
            assertEquals(1, panel.originCombo().getItemCount(), "a vessel at sea starts from its current position only");
            assertEquals(VoyagePlannerPanel.AT_SEA, panel.originCombo().getItemAt(0));
            assertTrue(panel.originIsReadOnly(), "shown as a read-only line");
            assertEquals("Current position, at sea", panel.originLine().getText());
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
    void recalculateAllRunsInTheBackgroundAndShowsTheSummary() throws Exception {
        when(voyages.recalculateUnfinished(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            java.util.function.BiConsumer<Integer, Integer> progress = call.getArgument(0);
            if (SwingUtilities.isEventDispatchThread()) {
                throw new IllegalStateException("must not run on the Swing thread");
            }
            progress.accept(1, 2);
            progress.accept(2, 2);
            return new com.fleetops.service.voyage.RecalculationSummary(1, List.of("V-2 MV-3 Vessel 3 to Muscat"),
                    List.of(), List.of());
        });

        SwingUtilities.invokeAndWait(() -> {
            panel.hideSummaryDialogForTest();
            panel.recalculateAll();
        });

        Ui.waitFor(() -> panel.lastRecalculation() != null);
        SwingUtilities.invokeAndWait(() -> assertEquals("2 recalculated, 1 still no route", panel.recalculateStatusText()));
        verify(voyages, org.mockito.Mockito.atLeast(2)).listVoyages();
    }

    @Test
    void aVesselAtAPortCanStartFromItsCurrentPositionOrThatPortOnly() throws Exception {
        Vessel docked = vessel(5);
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(cygnus, docked));
        when(voyages.originPortOf(5)).thenReturn(java.util.Optional.of(DOHA));
        SwingUtilities.invokeAndWait(panel::shown);
        Ui.waitFor(() -> panel.vesselCombo().getItemCount() == 2);

        SwingUtilities.invokeAndWait(() -> panel.vesselCombo().setSelectedItem(docked));
        Ui.waitFor(() -> panel.originCombo().getItemCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Current position, at port Doha", panel.originCombo().getItemAt(0));
            assertSame(DOHA, panel.originCombo().getItemAt(1), "that port and no other");
            assertFalse(panel.originIsReadOnly());
            panel.vesselCombo().setSelectedItem(cygnus);
        });
        Ui.waitFor(() -> panel.originCombo().getItemCount() == 1);
        SwingUtilities.invokeAndWait(() -> assertTrue(panel.originIsReadOnly(), "the list follows the selected vessel"));
    }

    @Test
    void editingAVoyageOffersTheOriginsOfItsVesselAndKeepsItsPortWhenStillAllowed() throws Exception {
        Vessel docked = vessel(5);
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(cygnus, docked));
        when(voyages.originPortOf(5)).thenReturn(java.util.Optional.of(DOHA));
        Voyage planned = voyage(14, docked, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        planned.setOrigin(DOHA);
        SwingUtilities.invokeAndWait(panel::shown);
        Ui.waitFor(() -> panel.vesselCombo().getItemCount() == 2);

        SwingUtilities.invokeAndWait(() -> panel.startEditingForTest(planned));
        Ui.waitFor(() -> panel.originCombo().getItemCount() == 2);

        SwingUtilities.invokeAndWait(() -> assertSame(DOHA, panel.originCombo().getSelectedItem()));
    }

    @Test
    void bothSplittersCanBeFoldedAndKeepTheirDividerWhenTheTabIsShownAgain() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(panel.formMapSplit().isOneTouchExpandable());
            assertTrue(panel.mapListSplit().isOneTouchExpandable());
            panel.setSize(1400, 800);
            panel.doLayout();
            panel.formMapSplit().setDividerLocation(333);
            panel.mapListSplit().setDividerLocation(222);
            panel.shown();
            panel.doLayout();
            assertEquals(333, panel.formMapSplit().getDividerLocation());
            assertEquals(222, panel.mapListSplit().getDividerLocation());
        });
    }

    @Test
    void aClickOnTheMapChoosesTheNearestDestinationPort() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            panel.startPickingDestination();
            panel.pointPicked(new GeoPoint(23.5, 58.0));
            assertSame(MUSCAT, panel.destCombo().getSelectedItem());
        });
    }

    @Test
    void aVoyageAndItsVesselOnTheMapSelectEachOther() throws Exception {
        Voyage planned = voyage(12, cygnus, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        stored.add(planned);
        MapSnapshot.VesselMark mark = new MapSnapshot.VesselMark(3, "MV-3", "Vessel 3", new GeoPoint(25.7, 53.0), 16, 90,
                7200, VesselStatus.IDLE, MapSnapshot.VesselState.NORMAL, 2, "Muscat", VoyageStatus.PLANNED, List.of());
        MapSnapshot withVessel = new MapSnapshot(List.of(), List.of(), List.of(mark), List.of(), List.of());
        LiveMapPanel[] map = new LiveMapPanel[1];
        VoyagePlannerPanel[] planner = new VoyagePlannerPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            map[0] = new LiveMapPanel(() -> withVessel, null);
            map[0].setSize(800, 600);
            planner[0] = new VoyagePlannerPanel(voyages, vessels, ports, new MapHost(map[0]), null);
            planner[0].shown();
            map[0].refresh();
        });
        Ui.waitFor(() -> map[0].getSnapshot().vessel(3) != null && planner[0].voyageList().table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> planner[0].openVoyage(12));
        Ui.waitFor(() -> map[0].getSelectedVessel() != null && map[0].getSelectedVessel().vesselId() == 3);

        SwingUtilities.invokeAndWait(() -> {
            planner[0].voyageList().table().clearSelection();
            planner[0].vesselSelected(mark);
        });
        Ui.waitFor(() -> planner[0].detail().voyage() != null && planner[0].detail().voyage().getVoyageId() == 12);
    }

    @Test
    void editingAPlannedVoyageSavesItThroughTheService() throws Exception {
        Voyage planned = voyage(12, cygnus, VoyageStatus.PLANNED, RouteStatus.ROUTED);
        stored.add(planned);
        when(voyages.editVoyage(12, 0, DOHA.getPortId(), MUSCAT.getPortId(), LocalDateTime.of(2026, 12, 2, 9, 30)))
                .thenReturn(planned);
        // The vessel is at Doha, the voyage's origin, so Doha stays a choice (origin rule).
        when(voyages.originPortOf(3)).thenReturn(java.util.Optional.of(DOHA));
        SwingUtilities.invokeAndWait(() -> panel.openVoyage(12));
        Ui.waitFor(() -> panel.detail().voyage() != null);

        SwingUtilities.invokeAndWait(() -> panel.detail().edit());
        Ui.waitFor(() -> panel.originCombo().getSelectedItem() == DOHA);
        SwingUtilities.invokeAndWait(() -> {
            panel.departureField().setText("2026-12-02 09:30");
            panel.onCalculate();
        });

        verify(voyages, timeout(2000)).editVoyage(12, 0, DOHA.getPortId(), MUSCAT.getPortId(),
                LocalDateTime.of(2026, 12, 2, 9, 30));
    }
}
