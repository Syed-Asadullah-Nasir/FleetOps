package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.MUSCAT;
import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.mark;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static com.fleetops.ui.operator.OperatorFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.awt.Point;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Optional;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The layout of the Operator screen: adjustable areas, the actions tabs, "Show my voyage" (NFR-04, NFR-05). */
@Tag("ui")
class OperatorLayoutTest {

    private final VesselService vessels = mock(VesselService.class);
    private final VoyageService voyages = mock(VoyageService.class);
    private final com.fleetops.service.voyage.FuelService fuel = mock(com.fleetops.service.voyage.FuelService.class);
    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);
    private final MapService map = mock(MapService.class);
    private final Vessel vessel = vessel(9);
    private final GeoPoint routeEnd = new GeoPoint(26.5, 50.55);

    private OperatorConsole console(Vessel assigned) throws Exception {
        MapSnapshot snapshot = new MapSnapshot(List.of(), List.of(),
                List.of(mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false)),
                List.of(new RouteLine(12, 9, List.of(vessel.getPosition(), routeEnd), 0, 105)), List.of());
        when(vessels.vesselOfOperator(OPERATOR.getUserId())).thenReturn(assigned);
        when(voyages.myActiveVoyage()).thenReturn(Optional.of(voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED)));
        when(map.snapshot()).thenReturn(snapshot);
        when(incidents.myIncidents()).thenReturn(List.of(
                incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null),
                incident(4, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.RESOLVED, "Done")));
        when(incidents.myRequests()).thenReturn(List.of());
        when(chat.history(9)).thenReturn(List.of());
        OperatorServices services = new OperatorServices(vessels, voyages, fuel, incidents, chat, map, new FleetEventPublisher());
        OperatorConsole[] screen = new OperatorConsole[1];
        SwingUtilities.invokeAndWait(() -> {
            screen[0] = new OperatorConsole(services, OPERATOR);
            screen[0].setSize(1280, 760);
            screen[0].doLayout();
        });
        return screen[0];
    }

    @Test
    void everyAreaSitsBehindADividerThatCanBeDraggedOrCollapsedWithOneClick() throws Exception {
        OperatorConsole screen = console(vessel);

        List<JSplitPane> splits = screen.splits();

        assertEquals(4, splits.size(), "details and map, reports and chat, actions and the rest, left and right");
        for (JSplitPane split : splits) {
            assertTrue(split.isOneTouchExpandable());
            assertTrue(split.isContinuousLayout());
        }
        assertEquals(JSplitPane.HORIZONTAL_SPLIT, splits.get(3).getOrientation());
    }

    @Test
    void theActionsAreThreeTabsWithMnemonicsAndHelpInRed() throws Exception {
        OperatorConsole screen = console(vessel);

        JTabbedPane tabs = screen.actions().tabs();

        assertEquals(List.of(ActionsPanel.PROGRESS, ActionsPanel.INCIDENT, ActionsPanel.REQUEST),
                List.of(tabs.getTitleAt(0), tabs.getTitleAt(1), tabs.getTitleAt(2)));
        assertEquals(KeyEvent.VK_U, tabs.getMnemonicAt(0));
        assertEquals(KeyEvent.VK_R, tabs.getMnemonicAt(1));
        assertEquals(KeyEvent.VK_A, tabs.getMnemonicAt(2));
        assertEquals(com.fleetops.ui.common.Theme.ERROR, tabs.getForegroundAt(2));
    }

    @Test
    void theIncidentFormsButtonOpensTheRequestTabWithTheIncidentsThatAreNotResolved() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));

        SwingUtilities.invokeAndWait(() -> {
            screen.actions().showTab(ActionsPanel.INCIDENT);
            screen.incidentForm().assistanceButton().doClick();
        });

        assertEquals(ActionsPanel.REQUEST, screen.actions().selectedTitle());
        Ui.waitFor(() -> screen.assistanceForm().incidentBox().getItemCount() == 2);
        assertEquals("INC-14 · Mechanical · High", screen.assistanceForm().incidentBox().getItemAt(1).toString());
        assertTrue(screen.assistanceForm().sendButton().isEnabled());
    }

    @Test
    void showMyVoyageZoomsTheMapToTheVesselAndItsRoute() throws Exception {
        OperatorConsole screen = console(vessel);
        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen.shownCard()));
        SwingUtilities.invokeAndWait(() -> {
            screen.map().setSize(500, 400);
            screen.map().refresh();
        });
        Ui.waitFor(() -> screen.map().getSnapshot().vessel(9) != null);

        SwingUtilities.invokeAndWait(() -> screen.voyageButton().doClick());

        GeoPoint centre = screen.map().toGeoPoint(new Point(250, 200));
        assertEquals((vessel.getPosition().lat() + routeEnd.lat()) / 2, centre.lat(), 0.05);
        assertEquals((vessel.getPosition().lng() + routeEnd.lng()) / 2, centre.lng(), 0.05);
    }

    @Test
    void theDetailsCardShowsTheRouteTheDistanceStillToGoAndTheRouteCheck() throws Exception {
        OperatorConsole screen = console(vessel);
        SwingUtilities.invokeAndWait(() -> screen.map().refresh());

        Ui.waitFor(() -> screen.status().route().equals("Doha → Muscat") && screen.status().remaining().endsWith("NM"));
        assertEquals("Clear: the route avoids every active restricted area.", screen.status().routeCheck());
    }

    @Test
    void withoutAVesselTheHelpRequestTabOffersNothingEither() throws Exception {
        OperatorConsole screen = console(null);
        Ui.waitFor(() -> OperatorConsole.MESSAGE.equals(screen.shownCard()));

        SwingUtilities.invokeAndWait(() -> {
            assertFalse(screen.assistanceForm().sendButton().isEnabled());
            assertFalse(screen.voyageButton().isShowing());
        });
    }
}
