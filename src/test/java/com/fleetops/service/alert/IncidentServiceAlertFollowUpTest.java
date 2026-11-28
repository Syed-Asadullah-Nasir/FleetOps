package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The alert of an incident or help request follows the record's status (FR-42, FR-81, NFR-13), the
 * "Assign to me" action and the count of waiting help requests for the login notice (FR-82).
 */
@Tag("unit")
class IncidentServiceAlertFollowUpTest extends IncidentServiceFixture {

    private Alert alertOf(String prefix) {
        return alertStartingWith(prefix).orElseThrow();
    }

    private Alert reminder() {
        return storedAlerts.stream().filter(a -> a.getType() == AlertType.HELP_REQUEST_REMINDER).findFirst().orElseThrow();
    }

    /** Lets the clock run past the reminder time so the request gets its critical reminder (FR-82). */
    private void raiseReminder() {
        service.remindUnansweredHelpRequests(LocalDateTime.now().plusMinutes(30));
    }

    // --- incidents -----------------------------------------------------------------------------------

    @Test
    void respondingToAnOpenIncidentAcknowledgesItsAlertAndAuditsIt() {
        Incident first = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        reportAsOperator(IncidentType.MEDICAL, IncidentSeverity.LOW);

        incidentService.respondToIncident(first.getIncidentId(), first.getVersion(), "Tug is on its way");

        Alert alert = alertOf("Incident #1 ");
        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());
        assertSame(DISPATCHER, alert.getHandledBy());
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "ACKNOWLEDGE", "OPEN", "ACKNOWLEDGED");
        assertEquals(AlertStatus.OPEN, alertOf("Incident #2 ").getStatus(), "the other incident's alert stays open");
    }

    @Test
    void inProgressAcknowledgesAndResolvedResolvesTheAlertAsTheDispatcher() {
        Incident incident = reportAsOperator(IncidentType.SECURITY, IncidentSeverity.CRITICAL);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.IN_PROGRESS);
        Alert alert = alertOf("Incident #1 ");
        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());

        loginAs(OTHER_DISPATCHER);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, alert.getResolutionNote());
        assertSame(OTHER_DISPATCHER, alert.getHandledBy(), "the Dispatcher who resolved the incident is kept");
        verify(audit).record(OTHER_DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "RESOLVE", "ACKNOWLEDGED", "RESOLVED");
    }

    @Test
    void reopeningAnIncidentLeavesItsAlertAcknowledged() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.MEDIUM);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.ACKNOWLEDGED);

        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.OPEN);

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertEquals(AlertStatus.ACKNOWLEDGED, alertOf("Incident #1 ").getStatus());
    }

    @Test
    void anAlertSomeoneElseChangedMeanwhileIsSkippedAndTheStatusChangeStands() {
        Incident incident = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        Alert alert = alertOf("Incident #1 ");
        when(alertRepository.save(argThat((Alert a) -> a != null && a.getAlertId() == alert.getAlertId())))
                .thenThrow(new ConcurrentUpdateException("alert"));

        Incident saved = incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(IncidentStatus.RESOLVED, saved.getStatus());
        verify(audit, never()).record(eq(DISPATCHER), eq(AuditEntityType.ALERT), anyInt(), anyString(), anyString(), anyString());
    }

    // --- help requests -------------------------------------------------------------------------------

    @Test
    void resolvingTheOnlyOpenRequestResolvesItsAlertAndTheReminderSoTheMarkerClears() {
        AssistanceRequest request = requestAsOperator(AssistanceType.TOWING);
        raiseReminder();
        assertEquals(AlertStatus.OPEN, reminder().getStatus());

        incidentService.updateRequestStatus(request.getRequestId(), request.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(AlertStatus.RESOLVED, alertOf("Help request #1 from").getStatus());
        assertEquals(AlertStatus.RESOLVED, reminder().getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, reminder().getResolutionNote());
        assertEquals(0, storedAlerts.stream().filter(a -> a.getStatus() != AlertStatus.RESOLVED).count(),
                "no open help alert is left, so the map no longer shows the vessel as help requested");
    }

    @Test
    void theReminderStaysWhileAnotherRequestOfTheVesselIsStillOpen() {
        AssistanceRequest first = requestAsOperator(AssistanceType.TOWING);
        requestAsOperator(AssistanceType.MEDICAL);
        raiseReminder();

        incidentService.updateRequestStatus(first.getRequestId(), first.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(AlertStatus.RESOLVED, alertOf("Help request #1 from").getStatus());
        assertEquals(AlertStatus.OPEN, alertOf("Help request #2 from").getStatus());
        assertEquals(AlertStatus.OPEN, reminder().getStatus());
    }

    @Test
    void answeringTheOnlyOpenRequestAcknowledgesItsAlertAndEndsTheReminder() {
        AssistanceRequest request = requestAsOperator(AssistanceType.FUEL_SUPPLY);
        raiseReminder();

        incidentService.respondToRequest(request.getRequestId(), request.getVersion(), "Bunker barge leaves at 14:00");

        Alert alert = alertOf("Help request #1 from");
        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "ACKNOWLEDGE", "OPEN", "ACKNOWLEDGED");
        assertEquals(AlertStatus.RESOLVED, reminder().getStatus(), "the request is answered, so the reminder no longer holds");
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, reminder().getAlertId(), "RESOLVE", "OPEN", "RESOLVED");
    }

    // --- assign to me and the login notice -----------------------------------------------------------

    @Test
    void assignToMeAssignsTheLoggedInDispatcher() {
        AssistanceRequest request = requestAsOperator(AssistanceType.ESCORT);
        loginAs(OTHER_DISPATCHER);

        AssistanceRequest saved = incidentService.assignToMe(request.getRequestId(), request.getVersion());

        assertSame(OTHER_DISPATCHER, saved.getAssignedTo());
        assertThrows(ConcurrentUpdateException.class, () -> incidentService.assignToMe(request.getRequestId(), 0));
        loginAs(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> incidentService.assignToMe(request.getRequestId(), request.getVersion()));
    }

    @Test
    void onlyHelpRequestsCreatedWhileNoDispatcherWasLoggedInAreHighlightedAtLogin() {
        AssistanceRequest missed = requestAsOperator(AssistanceType.TOWING);
        java.time.LocalDateTime createdAt = missed.getCreatedAt();
        IncidentService afterAGap = withPresence(createdAt.minusMinutes(10));
        IncidentService whileSomeoneWasThere = withPresence(createdAt.plusMinutes(10));

        assertEquals(1, afterAGap.countWaitingHelpRequests(), "created after the last Dispatcher left");
        assertEquals(0, whileSomeoneWasThere.countWaitingHelpRequests(), "created while a Dispatcher was logged in");
    }

    @Test
    void withoutAKnownPresenceEveryOpenHelpRequestIsHighlighted() {
        requestAsOperator(AssistanceType.TOWING);

        assertEquals(1, withPresence(null).countWaitingHelpRequests());
    }

    private IncidentService withPresence(java.time.LocalDateTime lastSeen) {
        return new IncidentService(incidents, requests, vessels, voyages, users, service, audit, work, new com.fleetops.observer.FleetEventPublisher(), auth,
                () -> java.util.Optional.ofNullable(lastSeen));
    }

    @Test
    void onlyHelpRequestsThatAreStillOpenAreCountedForTheLoginNotice() {
        requestAsOperator(AssistanceType.TOWING);
        AssistanceRequest answered = requestAsOperator(AssistanceType.MEDICAL);
        AssistanceRequest resolved = requestAsOperator(AssistanceType.OTHER);
        incidentService.respondToRequest(answered.getRequestId(), answered.getVersion(), "On it");
        incidentService.updateRequestStatus(resolved.getRequestId(), resolved.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(1, incidentService.countWaitingHelpRequests());
        loginAs(OPERATOR);
        assertThrows(AccessDeniedException.class, () -> incidentService.countWaitingHelpRequests());
    }
}
