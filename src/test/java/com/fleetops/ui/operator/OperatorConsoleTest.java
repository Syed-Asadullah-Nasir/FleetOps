package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.DOHA;
import static com.fleetops.ui.operator.OperatorFixtures.MUSCAT;
import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.mark;
import static com.fleetops.ui.operator.OperatorFixtures.portMark;
import static com.fleetops.ui.operator.OperatorFixtures.snapshotWith;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static com.fleetops.ui.operator.OperatorFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.map.MapMode;
import java.util.List;
import java.util.Optional;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Operator screen as a whole (FR-45 to FR-51, FR-58, FR-60, FR-85), on mocked services. */
@Tag("ui")
class OperatorConsoleTest {

    private final VesselService vessels = mock(VesselService.class);
    private final VoyageService voyages = mock(VoyageService.class);
    private final com.fleetops.service.voyage.FuelService fuel = mock(com.fleetops.service.voyage.FuelService.class);
    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);
    private final MapService map = mock(MapService.class);
    private final Vessel vessel = vessel(9);
    private Voyage voyage = voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED);
    private MapSnapshot snapshot = snapshotWith(mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false));
    private final Incident ownIncident = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.ACKNOWLEDGED, "Standby, tug assigned");

    private OperatorConsole console(Vessel assigned) throws Exception {
        when(vessels.vesselOfOperator(OPERATOR.getUserId())).thenReturn(assigned);
        when(voyages.myActiveVoyage()).thenAnswer(call -> Optional.ofNullable(voyage));
        when(map.snapshot()).thenAnswer(call -> snapshot);
        when(incidents.myIncidents()).thenReturn(List.of(ownIncident));
        when(incidents.myRequests()).thenReturn(List.of());
        when(chat.history(9)).thenReturn(List.of());
        OperatorServices services = new OperatorServices(vessels, voyages, fuel, incidents, chat, map, new FleetEventPublisher());
        OperatorConsole[] screen = new OperatorConsole[1];
        SwingUtilities.invokeAndWait(() -> screen[0] = new OperatorConsole(services, OPERATOR));
        return screen[0];
    }

    // --- a usable vessel ----------------------------------------------------------------------------

    @Test
    void anOperatorWithAVesselSeesTheDashboardWithTheStatusOfThatVessel() throws Exception {
        OperatorConsole screen = console(vessel);

        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("MV-9 Iris 9", screen.status().vesselName());
            assertEquals("Muscat", screen.status().destination());
            assertEquals("In transit", screen.status().voyageStatus());
            assertTrue(screen.progress().submitButton().isEnabled());
            assertTrue(screen.incidentForm().submitButton().isEnabled());
            assertTrue(screen.incidentForm().assistanceButton().isEnabled());
            assertTrue(screen.chat().sendButton().isEnabled());
        });
    }

    @Test
    void theProgressFormStartsFromTheVesselAndTheReportsAreLoaded() throws Exception {
        OperatorConsole screen = console(vessel);

        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()) && screen.reports().rows().size() == 1);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("13", screen.progress().speedField().getText());
            assertEquals("7200", screen.progress().fuelField().getText());
            assertEquals("INC-14", OperatorText.reportId(screen.reports().rows().get(0)));
        });
    }

    @Test
    void theMapComesFromTheMapServiceWhichFiltersToTheOwnVessel() throws Exception {
        OperatorConsole screen = console(vessel);

        SwingUtilities.invokeAndWait(() -> screen.map().refresh());

        Ui.waitFor(() -> screen.map().getSnapshot().vessel(9) != null);
        assertEquals(1, screen.map().getSnapshot().vessels().size());
        assertEquals(MapMode.VIEW, screen.map().getMode(), "the Operator map is a view map");
        assertTrue(screen.map().overlays().isCollapsed(com.fleetops.ui.map.OverlayState.Overlay.VESSEL_CARD),
                "the vessel card starts as its chip: the status card says the same");
    }

    @Test
    void theStatusFollowsTheMapSoADockedVesselShowsTheBlueSentence() throws Exception {
        snapshot = snapshotWith(mark(vessel, VesselState.SHELTERING, portMark(DOHA), MUSCAT, VoyageStatus.HELD, false));
        voyage = voyage(vessel, VoyageStatus.HELD, RouteStatus.NO_ROUTE);
        OperatorConsole screen = console(vessel);

        Ui.waitFor(() -> {
            SwingUtilities.invokeLater(() -> screen.map().refresh());
            return screen.status().dockedText() != null;
        });

        assertTrue(screen.status().dockedText().contains("docked at Doha"), screen.status().dockedText());
        assertEquals("At port · waiting for a route", screen.status().voyageStatus());
    }

    @Test
    void theFuelPanelShowsTheReserveAndTheRangeTheFuelServiceWorksOut() throws Exception {
        when(fuel.minimumReserveT()).thenReturn(500.0);
        when(fuel.rangeNm(vessel)).thenReturn(13400.0);

        OperatorConsole screen = console(vessel);

        Ui.waitFor(() -> "13,400 NM".equals(screen.status().range()));
        assertEquals("500 t", screen.status().reserve());
    }

    @Test
    void reloadingShowsANewVoyageStatus() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> "In transit".equals(screen.status().voyageStatus()));
        voyage.setStatus(VoyageStatus.HELD);

        SwingUtilities.invokeAndWait(screen::reload);

        Ui.waitFor(() -> "Held".equals(screen.status().voyageStatus()));
    }

    // --- the position is clicked on the map ----------------------------------------------------------

    @Test
    void thePickButtonTurnsTheMapIntoAPickMapAndAClickFillsThePositionAndEndsPicking() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));

        SwingUtilities.invokeAndWait(() -> screen.progress().pickButton().doClick());
        assertEquals(MapMode.PICK_POINT, screen.map().getMode());

        GeoPoint clicked = new GeoPoint(27.5, 51.2);
        SwingUtilities.invokeAndWait(() -> screen.onPointPicked(clicked));

        assertEquals(MapMode.VIEW, screen.map().getMode());
        assertEquals(clicked, screen.progress().position());
        assertFalse(screen.progress().pickButton().isSelected());
    }

    @Test
    void useCurrentPositionEndsPickingToo() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));
        SwingUtilities.invokeAndWait(() -> screen.progress().pickButton().doClick());

        SwingUtilities.invokeAndWait(() -> screen.progress().currentButton().doClick());

        assertEquals(MapMode.VIEW, screen.map().getMode());
        assertEquals(vessel.getPosition(), screen.progress().position());
    }

    @Test
    void selectingAReportShowsItsMessagesInTheChat() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> screen.reports().rows().size() == 1);

        SwingUtilities.invokeAndWait(() -> screen.selectReport(CaseRow.of(ownIncident)));

        assertEquals("Messages with the Dispatcher · INC-14", screen.chat().titleText());
    }

    // --- FR-85: no usable vessel -----------------------------------------------------------------------

    @Test
    void anAccountWithoutAVesselSeesAnExplanationAndNoActions() throws Exception {
        OperatorConsole screen = console(null);

        Ui.waitFor(() -> OperatorConsole.MESSAGE.equals(screen.shownCard()));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("No vessel assigned", screen.messageHeading());
            assertTrue(screen.messageText().contains("not linked to a vessel"), screen.messageText());
            assertFalse(screen.progress().submitButton().isEnabled());
            assertFalse(screen.progress().pickButton().isEnabled());
            assertFalse(screen.incidentForm().submitButton().isEnabled());
            assertFalse(screen.incidentForm().assistanceButton().isEnabled());
            assertFalse(screen.chat().sendButton().isEnabled());
        });
        assertNull(screen.vessel());
        verify(incidents, never()).myIncidents();
        verify(incidents, never()).myRequests();
        verify(chat, never()).history(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void anAccountWithARetiredVesselSeesWhyAndNoActions() throws Exception {
        Vessel retired = vessel(9);
        retired.setStatus(VesselStatus.RETIRED);
        OperatorConsole screen = console(retired);

        Ui.waitFor(() -> OperatorConsole.MESSAGE.equals(screen.shownCard()));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Your vessel is retired", screen.messageHeading());
            assertTrue(screen.messageText().contains("Iris 9 is retired"), screen.messageText());
            assertFalse(screen.incidentForm().submitButton().isEnabled());
            assertFalse(screen.progress().submitButton().isEnabled());
        });
    }

    @Test
    void whenAnAdministratorLinksAVesselLaterTheNextReloadShowsTheDashboard() throws Exception {
        OperatorConsole screen = console(null);
        Ui.waitFor(() -> OperatorConsole.MESSAGE.equals(screen.shownCard()));
        when(vessels.vesselOfOperator(OPERATOR.getUserId())).thenReturn(vessel);

        SwingUtilities.invokeAndWait(screen::reload);

        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));
        assertNotNull(screen.vessel());
        Ui.waitFor(() -> screen.incidentForm().submitButton().isEnabled());
    }
}
