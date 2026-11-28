package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.DISPATCHER;
import static com.fleetops.ui.operator.OperatorFixtures.MUSCAT;
import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.mark;
import static com.fleetops.ui.operator.OperatorFixtures.message;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static com.fleetops.ui.operator.OperatorFixtures.voyage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.MapMode;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The two pages of the Operator screen: one shared map, quick actions, badges and divider memory (NFR-04, NFR-05). */
@Tag("ui")
class OperatorPagesTest {

    private final VesselService vessels = mock(VesselService.class);
    private final VoyageService voyages = mock(VoyageService.class);
    private final FuelService fuel = mock(FuelService.class);
    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);
    private final MapService map = mock(MapService.class);
    private final Vessel vessel = vessel(9);
    private final Incident incident = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.OPEN, null);
    private final List<ChatMessage> history = new ArrayList<>();

    private OperatorConsole console() throws Exception {
        MapSnapshot snapshot = new MapSnapshot(List.of(), List.of(),
                List.of(mark(vessel, VesselState.NORMAL, null, MUSCAT, VoyageStatus.IN_TRANSIT, false)), List.of(), List.of());
        when(vessels.vesselOfOperator(OPERATOR.getUserId())).thenReturn(vessel);
        when(voyages.myActiveVoyage()).thenReturn(Optional.of(voyage(vessel, VoyageStatus.IN_TRANSIT, RouteStatus.ROUTED)));
        when(map.snapshot()).thenReturn(snapshot);
        when(incidents.myIncidents()).thenAnswer(call -> List.of(incident));
        when(incidents.myRequests()).thenReturn(List.of());
        when(chat.history(9)).thenAnswer(call -> List.copyOf(history));
        OperatorServices services = new OperatorServices(vessels, voyages, fuel, incidents, chat, map, new FleetEventPublisher());
        OperatorConsole[] screen = new OperatorConsole[1];
        SwingUtilities.invokeAndWait(() -> {
            screen[0] = new OperatorConsole(services, OPERATOR);
            screen[0].setSize(1280, 760);
            screen[0].doLayout();
        });
        Ui.waitFor(() -> OperatorConsole.DASHBOARD.equals(screen[0].shownCard()));
        return screen[0];
    }

    private static String title(OperatorConsole screen, int page) throws Exception {
        String[] title = new String[1];
        SwingUtilities.invokeAndWait(() -> title[0] = screen.pages().getTitleAt(page));
        return title[0];
    }

    @Test
    void theScreenHasTwoPagesWithMnemonicsAndOpensOnMyVessel() throws Exception {
        OperatorConsole screen = console();

        assertEquals(OperatorConsole.PAGE_VESSEL, title(screen, 0));
        assertEquals(OperatorConsole.PAGE_ACTIONS, title(screen, 1));
        assertEquals(0, screen.pages().getSelectedIndex());
        assertEquals(KeyEvent.VK_M, screen.pages().getMnemonicAt(0));
        assertEquals(KeyEvent.VK_P, screen.pages().getMnemonicAt(1));
    }

    @Test
    void theOneMapMovesIntoThePageThatIsOpenAndPickingEndsWhenTheOperatorLeaves() throws Exception {
        OperatorConsole screen = console();
        SwingUtilities.invokeAndWait(() -> assertSame(screen.overviewMapSlot(), screen.map().getParent()));

        SwingUtilities.invokeAndWait(() -> {
            screen.pages().setSelectedIndex(1);
            screen.progress().pickButton().doClick();
        });
        SwingUtilities.invokeAndWait(() -> {
            assertSame(screen.actionsMapSlot(), screen.map().getParent());
            assertEquals(MapMode.PICK_POINT, screen.map().getMode());
        });

        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(0));

        SwingUtilities.invokeAndWait(() -> {
            assertSame(screen.overviewMapSlot(), screen.map().getParent(), "the same map, not a second one");
            assertEquals(MapMode.VIEW, screen.map().getMode());
            assertTrue(!screen.progress().pickButton().isSelected());
        });
    }

    @Test
    void theQuickButtonsOpenTheSecondPageWithThatForm() throws Exception {
        OperatorConsole screen = console();

        SwingUtilities.invokeAndWait(() -> screen.quickIncident().doClick());
        assertEquals(1, screen.pages().getSelectedIndex());
        assertEquals(ActionsPanel.INCIDENT, screen.actions().selectedTitle());

        SwingUtilities.invokeAndWait(() -> {
            screen.pages().setSelectedIndex(0);
            screen.quickRequest().doClick();
        });
        assertEquals(1, screen.pages().getSelectedIndex());
        assertEquals(ActionsPanel.REQUEST, screen.actions().selectedTitle());
    }

    @Test
    void aNewDispatcherAnswerGivesMyVesselABadgeUntilTheOperatorOpensIt() throws Exception {
        OperatorConsole screen = console();
        Ui.waitFor(() -> screen.reports().rows().size() == 1);
        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(1));

        incident.setResponse("Tug assigned");
        incident.setStatus(IncidentStatus.ACKNOWLEDGED);
        SwingUtilities.invokeAndWait(screen.reports()::reload);

        Ui.waitFor(() -> (OperatorConsole.PAGE_VESSEL + " (1)").equals(screen.pages().getTitleAt(0)));
        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(0));
        assertEquals(OperatorConsole.PAGE_VESSEL, title(screen, 0));
    }

    @Test
    void aNewDispatcherMessageGivesReportAndUpdateABadgeUntilTheChatIsShown() throws Exception {
        history.add(message(1, vessel, DISPATCHER, "Hello"));
        OperatorConsole screen = console();
        Ui.waitFor(() -> screen.chat().shownMessages().size() == 1);

        history.add(message(2, vessel, OPERATOR, "My own message"));
        history.add(message(3, vessel, DISPATCHER, "Please confirm your fuel"));
        SwingUtilities.invokeAndWait(screen.chat()::reload);

        Ui.waitFor(() -> (OperatorConsole.PAGE_ACTIONS + " (1)").equals(screen.pages().getTitleAt(1)));
        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(1));
        assertEquals(OperatorConsole.PAGE_ACTIONS, title(screen, 1));
    }

    @Test
    void eachPageKeepsItsDividersWhileTheOperatorSwitchesPages() throws Exception {
        OperatorConsole screen = console();
        JSplitPane overview = screen.splits().get(1);
        SwingUtilities.invokeAndWait(() -> overview.setDividerLocation(300));

        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(1));
        SwingUtilities.invokeAndWait(() -> screen.pages().setSelectedIndex(0));

        assertEquals(300, overview.getDividerLocation());
        assertEquals(4, screen.splits().size(), "two adjustable areas on each page");
    }

    @Test
    void theFormsCardIsAsTallAsTheOpenFormSoTheChatGetsTheRest() throws Exception {
        OperatorConsole screen = console();
        int[] heights = new int[2];

        SwingUtilities.invokeAndWait(() -> {
            screen.pages().setSelectedIndex(1);
            screen.actions().showTab(ActionsPanel.PROGRESS);
            heights[0] = screen.actions().tabs().getPreferredSize().height;
            screen.actions().showTab(ActionsPanel.REQUEST);
            heights[1] = screen.actions().tabs().getPreferredSize().height;
        });

        assertTrue(heights[0] < heights[1], "the short progress form leaves no empty area: " + heights[0] + " < " + heights[1]);
    }
}
