package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.Incident;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.Choice;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The incident form (FR-45): the schema's types and severities, a description, the service decides the rest. */
@Tag("ui")
class IncidentFormTest {

    private final IncidentService incidents = mock(IncidentService.class);
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final AtomicInteger sent = new AtomicInteger();
    private final AtomicInteger assistance = new AtomicInteger();

    private IncidentForm form() throws Exception {
        IncidentForm[] form = new IncidentForm[1];
        SwingUtilities.invokeAndWait(() -> {
            form[0] = new IncidentForm(incidents, sent::incrementAndGet, assistance::incrementAndGet) {
                private static final long serialVersionUID = 1L;

                @Override
                void showError(Throwable error) {
                    errors.add(error);
                }
            };
            form[0].setActionsEnabled(true);
        });
        return form[0];
    }

    private static <T> void choose(javax.swing.JComboBox<Choice<T>> box, T value) {
        for (int i = 0; i < box.getItemCount(); i++) {
            if (value.equals(box.getItemAt(i).value())) {
                box.setSelectedIndex(i);
                return;
            }
        }
        throw new AssertionError(value + " is not offered");
    }

    @Test
    void theChoicesAreTheTypesAndSeveritiesOfTheSchema() throws Exception {
        IncidentForm form = form();

        List<String> types = Arrays.stream(IncidentType.values()).map(Enum::name).toList();
        assertEquals(List.of("MECHANICAL", "MEDICAL", "COLLISION_RISK", "SECURITY", "OTHER"), types);
        assertEquals(types.size() + 1, form.typeBox().getItemCount());
        assertNull(form.typeBox().getItemAt(0).value(), "the first entry only asks the operator to choose");
        assertEquals(List.of("LOW", "MEDIUM", "HIGH", "CRITICAL"),
                Arrays.stream(IncidentSeverity.values()).map(Enum::name).toList());
        assertEquals(IncidentSeverity.values().length + 1, form.severityBox().getItemCount());
        assertEquals("Collision risk", form.typeBox().getItemAt(3).toString());
    }

    @Test
    void submittingSendsTheDraftAndClearsTheForm() throws Exception {
        Incident saved = incident(14, vessel(9), IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null);
        when(incidents.reportIncident(any())).thenReturn(saved);
        IncidentForm form = form();
        SwingUtilities.invokeAndWait(() -> {
            choose(form.typeBox(), IncidentType.MECHANICAL);
            choose(form.severityBox(), IncidentSeverity.HIGH);
            form.description().setText("Unusual vibration in the main engine");
        });

        SwingUtilities.invokeAndWait(() -> form.submitButton().doClick());

        Ui.waitFor(() -> sent.get() == 1);
        ArgumentCaptor<Incident> draft = ArgumentCaptor.forClass(Incident.class);
        verify(incidents).reportIncident(draft.capture());
        assertEquals(IncidentType.MECHANICAL, draft.getValue().getIncidentType());
        assertEquals(IncidentSeverity.HIGH, draft.getValue().getSeverity());
        assertEquals("Unusual vibration in the main engine", draft.getValue().getDescription());
        assertEquals("Your incident INC-14 was sent to the Dispatchers.", form.resultText());
        assertEquals("", form.description().getText());
        assertNull(((Choice<?>) form.typeBox().getSelectedItem()).value());
        assertTrue(form.submitButton().isEnabled());
        assertTrue(errors.isEmpty());
    }

    @Test
    void whatIsMissingIsReportedByTheServiceInPlainWordsAndTheFormKeepsWhatWasTyped() throws Exception {
        when(incidents.reportIncident(any())).thenThrow(new ValidationException("incidentType", "Please choose the incident type."));
        IncidentForm form = form();
        SwingUtilities.invokeAndWait(() -> form.description().setText("Something happened"));

        SwingUtilities.invokeAndWait(() -> form.submitButton().doClick());

        Ui.waitFor(() -> errors.size() == 1 && form.submitButton().isEnabled());
        assertEquals("Please choose the incident type.", errors.get(0).getMessage());
        assertEquals("Something happened", form.description().getText());
        assertEquals(0, sent.get());
    }

    @Test
    void theRequestAssistanceButtonOpensTheHelpRequestForm() throws Exception {
        IncidentForm form = form();

        SwingUtilities.invokeAndWait(() -> form.assistanceButton().doClick());

        assertEquals(1, assistance.get());
        verify(incidents, never()).reportIncident(any());
    }

    @Test
    void withoutAUsableVesselNothingCanBeSent() throws Exception {
        IncidentForm form = form();

        SwingUtilities.invokeAndWait(() -> form.setActionsEnabled(false));

        assertFalse(form.submitButton().isEnabled());
        assertFalse(form.assistanceButton().isEnabled());
        assertFalse(form.description().isEnabled());
    }
}
