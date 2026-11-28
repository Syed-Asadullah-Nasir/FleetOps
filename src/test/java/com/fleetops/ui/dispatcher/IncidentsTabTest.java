package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.CaseFixtures.DISPATCHER;
import static com.fleetops.ui.dispatcher.CaseFixtures.OPERATOR;
import static com.fleetops.ui.dispatcher.CaseFixtures.incident;
import static com.fleetops.ui.dispatcher.CaseFixtures.message;
import static com.fleetops.ui.dispatcher.CaseFixtures.request;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The Incidents tab: one filtered list (FR-49), the detail with Respond, statuses and "Assign to me" (FR-50),
 * the highlight and notice of waiting help requests (FR-82) and the chat with the vessel (FR-48).
 */
@Tag("ui")
class IncidentsTabTest {

    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);
    private final VesselService vessels = mock(VesselService.class);
    private final Vessel iris = DispatcherFixtures.vessel(9);
    private final Incident engine = incident(3, iris, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, 10);
    private final AssistanceRequest tow = request(2, iris, AssistanceType.TOWING, IncidentStatus.OPEN, 20);
    private final AssistanceRequest answered = request(1, iris, AssistanceType.MEDICAL, IncidentStatus.ACKNOWLEDGED, 5);

    private IncidentsTab create() throws Exception {
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(iris));
        when(incidents.listIncidents(any(), any(), any())).thenReturn(List.of(engine));
        when(incidents.listRequests(any(), any())).thenReturn(List.of(tow, answered));
        IncidentsTab[] tab = new IncidentsTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new IncidentsTab(incidents, chat, vessels, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)), null);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 3);
        return tab[0];
    }

    private void select(IncidentsTab tab, String label) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < tab.table().getRowCount(); i++) {
                if (label.equals(tab.table().getValueAt(i, 0))) {
                    tab.table().setRowSelectionInterval(i, i);
                }
            }
        });
    }

    @Test
    void incidentsAndHelpRequestsShareOneListWithDashesWhereAColumnDoesNotApply() throws Exception {
        IncidentsTab tab = create();

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Help request #2", tab.table().getValueAt(0, 0));
            assertEquals("Incident #3", tab.table().getValueAt(1, 0));
            assertEquals("-", tab.table().getValueAt(0, 3), "help requests have no severity");
            assertEquals("High", tab.table().getValueAt(1, 3));
            assertEquals("Not assigned", tab.table().getValueAt(0, 5));
            assertEquals("-", tab.table().getValueAt(1, 5), "incidents have no assignee");
        });
    }

    @Test
    void choosingASeverityAsksForIncidentsOnly() throws Exception {
        IncidentsTab tab = create();

        SwingUtilities.invokeAndWait(() -> tab.severityBox().setSelectedIndex(1 + IncidentSeverity.HIGH.ordinal()));

        verify(incidents, timeout(2000)).listIncidents(null, IncidentSeverity.HIGH, null);
        Ui.waitFor(() -> tab.table().getRowCount() == 1);
    }

    @Test
    void theNoticeShowsTheOpenHelpRequestsOnly() throws Exception {
        IncidentsTab tab = create();

        SwingUtilities.invokeAndWait(tab::showWaitingHelpRequests);

        verify(incidents, timeout(2000)).listRequests(IncidentStatus.OPEN, null);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(CaseFilter.TypeChoice.ALL_HELP_REQUESTS, tab.typeBox().getSelectedItem());
            assertEquals(IncidentStatus.OPEN, tab.statusBox().getItemAt(tab.statusBox().getSelectedIndex()).value());
        });
    }

    @Test
    void theDetailOffersTheOtherStatusesAndAssignOnlyForHelpRequests() throws Exception {
        IncidentsTab tab = create();

        select(tab, "Incident #3");
        SwingUtilities.invokeAndWait(() -> {
            IncidentDetailPanel detail = tab.detail();
            assertFalse(detail.statusButton(IncidentStatus.OPEN).isEnabled(), "the current status");
            assertTrue(detail.statusButton(IncidentStatus.IN_PROGRESS).isEnabled());
            assertFalse(detail.assignButton().isVisible());
            detail.onStatus(IncidentStatus.IN_PROGRESS);
        });
        verify(incidents, timeout(2000)).updateIncidentStatus(3, 0, IncidentStatus.IN_PROGRESS);

        select(tab, "Help request #2");
        SwingUtilities.invokeAndWait(() -> assertTrue(tab.detail().assignButton().isVisible()));
        // the status change above may still run in the background; its buttons come back when it is done
        Ui.waitFor(() -> tab.detail().assignButton().isEnabled());
        SwingUtilities.invokeAndWait(() -> tab.detail().onAssign());
        verify(incidents, timeout(2000)).assignToMe(2, 0);
    }

    @Test
    void aFirstResponseIsSentWithoutAQuestion() throws Exception {
        IncidentsTab tab = create();
        select(tab, "Help request #2");

        SwingUtilities.invokeAndWait(() -> {
            tab.detail().responseArea().setText("Tug leaves Dubai at 14:00");
            tab.detail().onRespond();
        });

        verify(incidents, timeout(2000)).respondToRequest(2, 0, "Tug leaves Dubai at 14:00");
        verify(incidents, never()).respondToIncident(anyInt(), anyInt(), any());
    }

    @Test
    void theChatShowsTheRecordsMessagesAndSendsLinkedToTheRecord() throws Exception {
        ChatMessage aboutRequest = message(1, iris, OPERATOR, "Engine stopped, need a tow", null, tow);
        ChatMessage aboutIncident = message(2, iris, DISPATCHER, "Noted", engine, null);
        List<ChatMessage> stored = new ArrayList<>(List.of(aboutRequest, aboutIncident));
        when(chat.history(9)).thenAnswer(call -> List.copyOf(stored));
        IncidentsTab tab = create();

        select(tab, "Help request #2");
        Ui.waitFor(() -> tab.chatPanel().shownMessages().equals(List.of(aboutRequest)));

        SwingUtilities.invokeAndWait(() -> tab.chatPanel().allBox().doClick());
        Ui.waitFor(() -> tab.chatPanel().shownMessages().size() == 2);

        SwingUtilities.invokeAndWait(() -> {
            tab.chatPanel().inputField().setText("Tug on its way");
            tab.chatPanel().onSend();
        });
        verify(chat, timeout(2000)).send(9, "Tug on its way", null, 2);
    }

    @Test
    void aNewMessageAboutTheOpenVesselReloadsTheChat() throws Exception {
        List<ChatMessage> stored = new ArrayList<>();
        when(chat.history(9)).thenAnswer(call -> List.copyOf(stored));
        IncidentsTab tab = create();
        select(tab, "Help request #2");
        verify(chat, timeout(2000)).history(9);

        ChatMessage reply = message(3, iris, OPERATOR, "Thanks", null, tow);
        stored.add(reply);
        tab.chatPanel().onEvent(new FleetEvent(FleetEventType.CHAT_MESSAGE, reply));

        Ui.waitFor(() -> tab.chatPanel().shownMessages().equals(List.of(reply)));
    }

    @Test
    void theLoginNoticeCountsTheWaitingRequestsAndOpensThem() throws Exception {
        when(incidents.countWaitingHelpRequests()).thenReturn(2);
        List<String> opened = new ArrayList<>();
        HelpRequestBanner[] banner = new HelpRequestBanner[1];
        SwingUtilities.invokeAndWait(() -> {
            banner[0] = new HelpRequestBanner(incidents, () -> opened.add("shown"));
            banner[0].reload();
        });

        Ui.waitFor(() -> banner[0].isVisible());
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("2 help requests are waiting for an answer.", banner[0].text());
            banner[0].showButton().doClick();
            assertFalse(banner[0].isVisible());
        });
        assertEquals(List.of("shown"), opened);
    }

    @Test
    void noNoticeWhenNothingIsWaiting() throws Exception {
        when(incidents.countWaitingHelpRequests()).thenReturn(0);
        HelpRequestBanner[] banner = new HelpRequestBanner[1];
        SwingUtilities.invokeAndWait(() -> {
            banner[0] = new HelpRequestBanner(incidents, () -> { });
            banner[0].reload();
        });

        verify(incidents, timeout(2000)).countWaitingHelpRequests();
        Thread.sleep(100);
        SwingUtilities.invokeAndWait(() -> assertFalse(banner[0].isVisible()));
    }
}
