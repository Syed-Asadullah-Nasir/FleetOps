package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.ChatThread;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The drafts the screen sends, and the help request with its note (FR-45, FR-46, FR-48, NFR-07). */
@Tag("unit")
class ReportDraftsAndAssistanceFlowTest {

    private final Vessel vessel = vessel(9);
    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);

    // --- drafts -------------------------------------------------------------------------------------

    @Test
    void anIncidentDraftCarriesOnlyTypeSeverityAndDescription() {
        Incident draft = ReportDrafts.incident(IncidentType.MEDICAL, IncidentSeverity.CRITICAL, "Crew member injured");

        assertEquals(IncidentType.MEDICAL, draft.getIncidentType());
        assertEquals(IncidentSeverity.CRITICAL, draft.getSeverity());
        assertEquals("Crew member injured", draft.getDescription());
        assertNull(draft.getVessel(), "the vessel comes from the account, never from the form");
        assertNull(draft.getReportedBy());
    }

    @Test
    void aNoChoiceStaysNullSoTheServiceCanSayWhatIsMissing() {
        Incident draft = ReportDrafts.incident(null, null, "");

        assertNull(draft.getIncidentType());
        assertNull(draft.getSeverity());
    }

    @Test
    void aRequestDraftCarriesTheKindOfHelpAndTheLinkedIncident() {
        Incident linked = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null);

        AssistanceRequest draft = ReportDrafts.request(AssistanceType.TOWING, linked);

        assertEquals(AssistanceType.TOWING, draft.getAssistanceType());
        assertSame(linked, draft.getIncident());
        assertNull(draft.getVessel());
        assertNull(ReportDrafts.request(AssistanceType.OTHER, null).getIncident());
    }

    // --- help request with a note ------------------------------------------------------------------

    private AssistanceRequest saved(int id) {
        return request(id, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);
    }

    @Test
    void aRequestWithoutANoteSendsNoChatMessage() {
        AssistanceRequest saved = saved(6);
        when(incidents.requestAssistance(any())).thenReturn(saved);

        AssistanceRequest result = AssistanceFlow.submit(incidents, chat, AssistanceType.TOWING, null, "   ");

        assertSame(saved, result);
        verify(chat, never()).send(anyInt(), anyString(), any(), any());
    }

    @Test
    void theNoteIsSentAsTheFirstChatMessageLinkedToTheRequest() {
        AssistanceRequest saved = saved(6);
        when(incidents.requestAssistance(any())).thenReturn(saved);
        Incident linked = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null);

        AssistanceFlow.submit(incidents, chat, AssistanceType.TOWING, linked, "  Engine dead, drifting.  ");

        ArgumentCaptor<AssistanceRequest> draft = ArgumentCaptor.forClass(AssistanceRequest.class);
        verify(incidents).requestAssistance(draft.capture());
        assertEquals(AssistanceType.TOWING, draft.getValue().getAssistanceType());
        assertSame(linked, draft.getValue().getIncident());
        verify(chat).send(eq(9), eq("Engine dead, drifting."), eq(null), eq(6));
    }

    @Test
    void theDispatchersChatShowsTheNoteWhenTheRequestIsSelected() {
        AssistanceRequest saved = saved(6);
        ChatMessage note = new ChatMessage(vessel, OPERATOR, "Engine dead, drifting.");
        note.setAssistanceRequest(saved);   // what ChatService.send does for a message with a request id
        ChatMessage other = new ChatMessage(vessel, OPERATOR, "General question");

        List<ChatMessage> shown = ChatThread.select(List.of(note, other), CaseRow.of(saved), false);

        assertEquals(List.of(note), shown);
        assertEquals(List.of(note, other), ChatThread.select(List.of(note, other), CaseRow.of(saved), true));
    }

    @Test
    void aTooLongNoteIsRefusedBeforeAnythingIsSent() {
        String tooLong = "x".repeat(ChatService.MAX_MESSAGE_LENGTH + 1);

        ValidationException e = assertThrows(ValidationException.class,
                () -> AssistanceFlow.submit(incidents, chat, AssistanceType.OTHER, null, tooLong));

        assertTrue(e.getMessage().contains("Nothing was sent"), e.getMessage());
        verify(incidents, never()).requestAssistance(any());
        verify(chat, never()).send(anyInt(), anyString(), any(), any());
    }

    @Test
    void ifTheServiceRefusesTheRequestNoNoteIsSent() {
        when(incidents.requestAssistance(any())).thenThrow(new ValidationException("assistanceType", "Please choose the kind of help you need."));

        assertThrows(ValidationException.class,
                () -> AssistanceFlow.submit(incidents, chat, null, null, "Please hurry"));

        verify(chat, never()).send(anyInt(), anyString(), any(), any());
    }

    @Test
    void ifOnlyTheNoteFailsTheOperatorIsToldTheRequestWasSent() {
        when(incidents.requestAssistance(any())).thenReturn(saved(6));
        when(chat.send(anyInt(), anyString(), any(), any())).thenThrow(new ValidationException("body", "The message is too long."));

        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> AssistanceFlow.submit(incidents, chat, AssistanceType.TOWING, null, "Engine dead"));

        assertTrue(e.getMessage().startsWith("Your help request HELP-6 was sent, but your note was not:"), e.getMessage());
        assertTrue(e.getMessage().endsWith("Please write the note in the chat."), e.getMessage());
    }
}
