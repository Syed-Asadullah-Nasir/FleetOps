package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.DispatcherFixtures.vessel;
import static com.fleetops.ui.dispatcher.DispatcherFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class VoyageDetailPanelTest {

    private final VoyageService voyages = mock(VoyageService.class);
    private final AtomicReference<Voyage> changed = new AtomicReference<>();
    private final AtomicReference<Voyage> edited = new AtomicReference<>();

    private VoyageDetailPanel create() throws Exception {
        when(voyages.recommendDiversion(12)).thenReturn(new DiversionRecommendation(
                DiversionRecommendation.Situation.NOTHING_REACHABLE, List.of(), 0, "Only hold."));
        VoyageDetailPanel[] panel = new VoyageDetailPanel[1];
        SwingUtilities.invokeAndWait(() -> panel[0] = new VoyageDetailPanel(voyages, changed::set, edited::set));
        return panel[0];
    }

    @Test
    void aPlannedVoyageWithARouteShowsItsDetailsAndCanStart() throws Exception {
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.PLANNED, RouteStatus.ROUTED);

        SwingUtilities.invokeAndWait(() -> panel.show(voyage, "Route found: 322 NM."));

        SwingUtilities.invokeAndWait(() -> {
            assertTrue(panel.startButton().isEnabled());
            assertFalse(panel.noRoute().isVisible());
            assertEquals("Route found: 322 NM.", panel.message());
        });
    }

    @Test
    void aVoyageWithoutARouteShowsTheOptions() throws Exception {
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);

        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));

        SwingUtilities.invokeAndWait(() -> {
            assertFalse(panel.startButton().isEnabled());
            assertTrue(panel.noRoute().isVisible());
        });
        verify(voyages, timeout(2000)).recommendDiversion(12);
    }

    @Test
    void resumingAHeldVoyageWithoutARouteKeepsItHeldAndGivesTheCauseAsAMessage() throws Exception {
        Voyage stillHeld = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        stillHeld.setRouteMessage("Blocked by an active restricted area: Red Zone.");
        when(voyages.recalculate(12, 0)).thenReturn(stillHeld);
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));

        SwingUtilities.invokeAndWait(panel::resume);

        Ui.waitFor(() -> changed.get() != null);
        assertEquals("V-12 MV-3: still no route, stays held. Blocked by an active restricted area: Red Zone.",
                changed.get().getRouteMessage());
    }

    @Test
    void startAndHoldCarryTheVersionTheDispatcherSaw() throws Exception {
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.PLANNED, RouteStatus.ROUTED);
        voyage.setVersion(5);
        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));

        SwingUtilities.invokeAndWait(() -> panel.startButton().doClick());
        verify(voyages, timeout(2000)).start(12, 5);

        SwingUtilities.invokeAndWait(panel::onHold);
        verify(voyages, timeout(2000)).hold(12, 5);
    }

    @Test
    void recalculatingCarriesTheVersionTheDispatcherSaw() throws Exception {
        Voyage routed = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.ROUTED);
        when(voyages.recalculate(12, 7)).thenReturn(routed);
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        voyage.setVersion(7);
        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));

        SwingUtilities.invokeAndWait(panel::resume);

        verify(voyages, timeout(2000)).recalculate(12, 7);
    }

    @Test
    void theDetailsSayWhereTheVesselIs() throws Exception {
        VoyageDetailPanel[] panel = new VoyageDetailPanel[1];
        com.fleetops.service.fleet.MapSnapshot.PortMark doha = new com.fleetops.service.fleet.MapSnapshot.PortMark(1, "P-1",
                "Doha", DispatcherFixtures.DOHA.getLocation());
        com.fleetops.service.fleet.MapSnapshot.VesselMark atDoha = new com.fleetops.service.fleet.MapSnapshot.VesselMark(3,
                "MV-3", "Vessel 3", doha.location(), 0, 0, 100, com.fleetops.domain.enums.VesselStatus.IDLE,
                com.fleetops.service.fleet.MapSnapshot.VesselState.SHELTERING, 2, "Muscat", VoyageStatus.PLANNED,
                List.of(), doha, false, null);
        SwingUtilities.invokeAndWait(() -> panel[0] = new VoyageDetailPanel(voyages, changed::set, edited::set,
                vesselId -> vesselId == 3 ? atDoha : null));
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.PLANNED, RouteStatus.NO_ROUTE);

        SwingUtilities.invokeAndWait(() -> panel[0].show(voyage, null));

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("At port Doha - waiting for a route to Muscat", panel[0].locationText());
            assertEquals("At port · waiting for a route", panel[0].statusText());
            assertEquals("Vessel 3 is docked at Doha for shelter, waiting for a route to Muscat.", panel[0].dockedText(),
                    "the blue info box says why it is docked");
        });
    }

    @Test
    void editingHandsTheVoyageToTheForm() throws Exception {
        VoyageDetailPanel panel = create();
        Voyage voyage = voyage(12, vessel(3), VoyageStatus.PLANNED, RouteStatus.ROUTED);
        SwingUtilities.invokeAndWait(() -> panel.show(voyage, null));

        SwingUtilities.invokeAndWait(panel::edit);

        assertEquals(voyage, edited.get());
    }
}
