package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.DISPATCHER;
import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.message;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import com.fleetops.service.alert.ChatService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.CaseRow;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The operator's chat (FR-48): the own vessel only, by report or as a whole, with the help request note first. */
@Tag("ui")
class OperatorChatPanelTest {

    private final Vessel vessel = vessel(9);
    private final ChatService chat = mock(ChatService.class);
    private final Incident incident = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.OPEN, null);
    private final AssistanceRequest help = request(6, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);
    private final ChatMessage note = message(1, vessel, OPERATOR, "Engine dead, drifting.");
    private final ChatMessage answer = message(2, vessel, DISPATCHER, "Tug assigned, keep your heading.");
    private final ChatMessage aboutIncident = message(3, vessel, OPERATOR, "Vibration stopped.");
    private final ChatMessage general = message(4, vessel, DISPATCHER, "Please confirm your fuel.");

    private OperatorChatPanel panel() throws Exception {
        note.setAssistanceRequest(help);
        answer.setAssistanceRequest(help);
        aboutIncident.setIncident(incident);
        when(chat.history(9)).thenAnswer(call -> List.of(note, answer, aboutIncident, general));
        OperatorChatPanel[] panel = new OperatorChatPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new OperatorChatPanel(chat, null);
            panel[0].showVessel(9);
        });
        Ui.waitFor(() -> panel[0].shownMessages().size() == 4);
        return panel[0];
    }

    @Test
    void withoutASelectedReportTheWholeHistoryOfTheVesselIsShown() throws Exception {
        OperatorChatPanel panel = panel();

        assertEquals(List.of(note, answer, aboutIncident, general), panel.shownMessages());
        assertEquals("Messages with the Dispatcher", panel.titleText());
        assertFalse(panel.allBox().isEnabled(), "nothing to narrow down yet");
        assertTrue(panel.sendButton().isEnabled());
    }

    @Test
    void aSelectedHelpRequestShowsItsNoteAsTheFirstMessageAndTheDispatchersAnswer() throws Exception {
        OperatorChatPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> panel.showRecord(CaseRow.of(help)));

        assertEquals(List.of(note, answer), panel.shownMessages());
        assertEquals("Messages with the Dispatcher · HELP-6", panel.titleText());
        assertTrue(panel.allBox().isEnabled());
    }

    @Test
    void showAllMessagesWidensItAgainAndClearingTheSelectionToo() throws Exception {
        OperatorChatPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> panel.showRecord(CaseRow.of(incident)));
        assertEquals(List.of(aboutIncident), panel.shownMessages());

        SwingUtilities.invokeAndWait(() -> panel.allBox().doClick());
        assertEquals(4, panel.shownMessages().size());

        SwingUtilities.invokeAndWait(() -> {
            panel.allBox().doClick();
            panel.showRecord(null);
        });
        assertEquals(4, panel.shownMessages().size());
    }

    @Test
    void aReportWithoutMessagesSaysSo() throws Exception {
        OperatorChatPanel panel = panel();
        Incident quiet = incident(20, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.OPEN, null);

        SwingUtilities.invokeAndWait(() -> panel.showRecord(CaseRow.of(quiet)));

        assertTrue(panel.shownMessages().isEmpty());
        assertEquals("No messages about INC-20 yet.", panel.emptyText());
    }

    @Test
    void aMessageIsLinkedToTheSelectedReport() throws Exception {
        when(chat.send(anyInt(), anyString(), any(), any())).thenReturn(message(5, vessel, OPERATOR, "Thanks"));
        OperatorChatPanel panel = panel();
        SwingUtilities.invokeAndWait(() -> {
            panel.showRecord(CaseRow.of(help));
            panel.inputField().setText("Thanks");
            panel.sendButton().doClick();
        });

        Ui.waitFor(() -> panel.inputField().getText().isEmpty());
        verify(chat).send(eq(9), eq("Thanks"), eq(null), eq(6));
        Ui.waitFor(() -> panel.sendButton().isEnabled());
    }

    @Test
    void aMessageWithoutASelectedReportIsGeneralAndAnIncidentOneIsLinkedToTheIncident() throws Exception {
        when(chat.send(anyInt(), anyString(), any(), any())).thenReturn(message(5, vessel, OPERATOR, "x"));
        OperatorChatPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> {
            panel.inputField().setText("Hello");
            panel.onSend();
        });
        Ui.waitFor(() -> panel.inputField().getText().isEmpty());
        verify(chat).send(9, "Hello", null, null);

        SwingUtilities.invokeAndWait(() -> {
            panel.showRecord(CaseRow.of(incident));
            panel.inputField().setText("About the engine");
            panel.onSend();
        });
        Ui.waitFor(() -> panel.inputField().getText().isEmpty());
        verify(chat).send(9, "About the engine", 14, null);
    }

    @Test
    void anEmptyMessageIsNotSent() throws Exception {
        OperatorChatPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> {
            panel.inputField().setText("   ");
            panel.onSend();
        });

        verify(chat, never()).send(anyInt(), anyString(), any(), any());
    }

    @Test
    void withoutAVesselTheChatIsClosed() throws Exception {
        OperatorChatPanel panel = panel();

        SwingUtilities.invokeAndWait(() -> panel.showVessel(null));

        assertTrue(panel.shownMessages().isEmpty());
        assertFalse(panel.sendButton().isEnabled());
        assertFalse(panel.inputField().isEnabled());
        assertEquals("There is no vessel to chat about.", panel.emptyText());
    }
}
