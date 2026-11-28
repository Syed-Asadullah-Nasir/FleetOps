package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AuthenticationException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Reminders for unanswered help requests (FR-82, FR-44, FR-81). */
@Tag("unit")
class AlertServiceReminderTest extends AlertServiceFixture {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);

    private AssistanceRequest request(int id, Vessel from, int minutesAgo) {
        AssistanceRequest request = new AssistanceRequest(from, null, OPERATOR, AssistanceType.TOWING);
        request.setRequestId(id);
        request.setCreatedAt(NOW.minusMinutes(minutesAgo));
        storedRequests.add(request);
        return request;
    }

    @Test
    void aRequestOpenForLongerThanFifteenMinutesGetsACriticalReminder() {
        request(7, vessel, 20);

        List<Alert> reminders = service.remindUnansweredHelpRequests(NOW);

        assertEquals(1, reminders.size());
        Alert reminder = reminders.get(0);
        assertEquals(AlertType.HELP_REQUEST_REMINDER, reminder.getType());
        assertEquals(AlertSeverity.CRITICAL, reminder.getSeverity());
        assertSame(vessel, reminder.getVessel());
        assertEquals("Help request #7 from Aurora has not been answered for 20 minutes.", reminder.getMessage());
        assertEquals(1, published.size());
    }

    @Test
    void newerRequestsAndExactlyFifteenMinutesGetNoReminder() {
        request(1, vessel, 10);
        request(2, otherVessel, 15);

        assertTrue(service.remindUnansweredHelpRequests(NOW).isEmpty());
    }

    @Test
    void acknowledgedRequestsCountAsAnswered() {
        request(1, vessel, 60).setStatus(IncidentStatus.ACKNOWLEDGED);
        request(2, otherVessel, 60).setStatus(IncidentStatus.IN_PROGRESS);

        assertTrue(service.remindUnansweredHelpRequests(NOW).isEmpty());
    }

    @Test
    void theWaitingTimeComesFromTheRule() {
        storedRules.add(new AlertRule(AlertType.HELP_REQUEST_REMINDER, 30.0, true, AlertSeverity.CRITICAL, ADMIN));
        request(1, vessel, 20);
        request(2, otherVessel, 31);

        List<Alert> reminders = service.remindUnansweredHelpRequests(NOW);

        assertEquals(List.of(otherVessel), reminders.stream().map(Alert::getVessel).toList());
    }

    @Test
    void aDisabledRuleRaisesNoReminders() {
        storedRules.add(new AlertRule(AlertType.HELP_REQUEST_REMINDER, null, false, AlertSeverity.CRITICAL, ADMIN));
        request(1, vessel, 60);

        assertTrue(service.remindUnansweredHelpRequests(NOW).isEmpty());
    }

    @Test
    void thereIsOnlyOneOpenReminderPerVessel() {
        request(1, vessel, 20);
        request(2, vessel, 40);

        assertEquals(1, service.remindUnansweredHelpRequests(NOW).size());
        assertTrue(service.remindUnansweredHelpRequests(NOW.plusMinutes(5)).isEmpty(), "no duplicate later either");
        assertEquals(1, storedAlerts.size());
    }

    @Test
    void theReminderIsResolvedOnceTheRequestIsAnswered() {
        AssistanceRequest request = request(1, vessel, 20);
        Alert reminder = service.remindUnansweredHelpRequests(NOW).get(0);
        request.setStatus(IncidentStatus.ACKNOWLEDGED);

        service.remindUnansweredHelpRequests(NOW.plusMinutes(1));

        assertEquals(AlertStatus.RESOLVED, reminder.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, reminder.getResolutionNote());
    }

    @Test
    void anotherVesselsReminderStaysWhileItsRequestWaits() {
        request(1, vessel, 20);
        AssistanceRequest other = request(2, otherVessel, 20);
        List<Alert> reminders = service.remindUnansweredHelpRequests(NOW);
        other.setStatus(IncidentStatus.ACKNOWLEDGED);

        service.remindUnansweredHelpRequests(NOW.plusMinutes(1));

        Alert mine = reminders.stream().filter(a -> a.getVessel() == vessel).findFirst().orElseThrow();
        Alert theirs = reminders.stream().filter(a -> a.getVessel() == otherVessel).findFirst().orElseThrow();
        assertEquals(AlertStatus.OPEN, mine.getStatus());
        assertEquals(AlertStatus.RESOLVED, theirs.getStatus());
    }

    @Test
    void remindersNeedALoginAndATime() {
        assertThrows(NullPointerException.class, () -> service.remindUnansweredHelpRequests(null));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.remindUnansweredHelpRequests(NOW));
    }
}
