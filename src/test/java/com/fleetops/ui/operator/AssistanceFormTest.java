package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.Choice;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComboBox;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The help request form (FR-46, FR-48): the schema's kinds of help, an optional incident and an optional note. */
@Tag("ui")
class AssistanceFormTest {

    private final Vessel vessel = vessel(9);
    private final IncidentService incidents = mock(IncidentService.class);
    private final ChatService chat = mock(ChatService.class);
    private final List<AssistanceRequest> sent = new CopyOnWriteArrayList<>();
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final AtomicInteger cancelled = new AtomicInteger();
    private final Incident open = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null);
    private final Incident working = incident(15, vessel, IncidentType.MEDICAL, IncidentSeverity.CRITICAL,
            IncidentStatus.IN_PROGRESS, null);
    private final Incident closed = incident(9, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.RESOLVED, "Done");

    private AssistanceForm form() throws Exception {
        AssistanceForm[] form = new AssistanceForm[1];
        SwingUtilities.invokeAndWait(() -> form[0] = new AssistanceForm(incidents, chat, List.of(open, closed, working),
                sent::add, cancelled::incrementAndGet) {
            private static final long serialVersionUID = 1L;

            @Override
            void showError(Throwable error) {
                errors.add(error);
            }
        });
        return form[0];
    }

    private static <T> void choose(JComboBox<Choice<T>> box, T value) {
        for (int i = 0; i < box.getItemCount(); i++) {
            if (value.equals(box.getItemAt(i).value())) {
                box.setSelectedIndex(i);
                return;
            }
        }
        throw new AssertionError(value + " is not offered");
    }

    @Test
    void theKindsOfHelpAreTheOnesOfTheSchema() throws Exception {
        AssistanceForm form = form();

        assertEquals(List.of("TOWING", "MEDICAL", "FUEL_SUPPLY", "ESCORT", "OTHER"),
                Arrays.stream(AssistanceType.values()).map(Enum::name).toList());
        assertEquals(AssistanceType.values().length + 1, form.typeBox().getItemCount());
        assertEquals("Fuel supply", form.typeBox().getItemAt(3).toString());
    }

    @Test
    void onlyIncidentsThatAreNotResolvedCanBeLinked() throws Exception {
        AssistanceForm form = form();

        assertEquals(List.of("No incident", "INC-14 · Mechanical · High", "INC-15 · Medical · Critical"),
                java.util.stream.IntStream.range(0, form.incidentBox().getItemCount())
                        .mapToObj(i -> form.incidentBox().getItemAt(i).toString()).toList());
    }

    @Test
    void sendingRequestsTheHelpWithTheNoteAndTheLinkedIncident() throws Exception {
        AssistanceRequest saved = request(6, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);
        when(incidents.requestAssistance(any())).thenReturn(saved);
        AssistanceForm form = form();
        SwingUtilities.invokeAndWait(() -> {
            choose(form.typeBox(), AssistanceType.TOWING);
            choose(form.incidentBox(), open);
            form.note().setText("Engine dead, drifting towards the shipping lane");
        });

        SwingUtilities.invokeAndWait(() -> form.sendButton().doClick());

        Ui.waitFor(() -> sent.size() == 1);
        ArgumentCaptor<AssistanceRequest> draft = ArgumentCaptor.forClass(AssistanceRequest.class);
        verify(incidents).requestAssistance(draft.capture());
        assertEquals(AssistanceType.TOWING, draft.getValue().getAssistanceType());
        assertSame(open, draft.getValue().getIncident());
        verify(chat).send(eq(9), eq("Engine dead, drifting towards the shipping lane"), eq(null), eq(6));
        assertSame(saved, sent.get(0));
        assertTrue(errors.isEmpty());
    }

    @Test
    void withoutANoteOrAnIncidentOnlyTheRequestIsSent() throws Exception {
        when(incidents.requestAssistance(any())).thenReturn(request(7, vessel, AssistanceType.ESCORT, IncidentStatus.OPEN, null));
        AssistanceForm form = form();
        SwingUtilities.invokeAndWait(() -> choose(form.typeBox(), AssistanceType.ESCORT));

        SwingUtilities.invokeAndWait(() -> form.sendButton().doClick());

        Ui.waitFor(() -> sent.size() == 1);
        verify(chat, never()).send(anyInt(), anyString(), any(), any());
        ArgumentCaptor<AssistanceRequest> draft = ArgumentCaptor.forClass(AssistanceRequest.class);
        verify(incidents).requestAssistance(draft.capture());
        assertEquals(null, draft.getValue().getIncident());
    }

    @Test
    void aMissingKindOfHelpIsReportedByTheServiceAndNothingIsSent() throws Exception {
        when(incidents.requestAssistance(any())).thenThrow(new ValidationException("assistanceType", "Please choose the kind of help you need."));
        AssistanceForm form = form();

        SwingUtilities.invokeAndWait(() -> form.sendButton().doClick());

        Ui.waitFor(() -> errors.size() == 1 && form.sendButton().isEnabled());
        assertEquals("Please choose the kind of help you need.", errors.get(0).getMessage());
        assertTrue(sent.isEmpty());
    }

    @Test
    void cancelTellsTheWindowToClose() throws Exception {
        AssistanceForm form = form();

        SwingUtilities.invokeAndWait(() -> form.cancelButton().doClick());

        assertEquals(1, cancelled.get());
        assertTrue(sent.isEmpty());
    }
}
