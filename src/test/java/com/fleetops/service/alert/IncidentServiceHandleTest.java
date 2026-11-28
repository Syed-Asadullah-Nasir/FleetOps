package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Responding, assigning and changing the status of incidents and help requests (FR-50, FR-52, FR-81, FR-83). */
@Tag("unit")
class IncidentServiceHandleTest extends IncidentServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private void assertNoAudit() {
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    // --- respond (FR-50) -----------------------------------------------------------------------------

    @Test
    void respondingToAnOpenIncidentSavesTheTextAndAcknowledgesIt() {
        Incident incident = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        incidentEvents.clear();

        Incident saved = incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(), "  Tug is on its way ");

        assertSame(incident, saved);
        assertEquals("Tug is on its way", saved.getResponse());
        assertEquals(IncidentStatus.ACKNOWLEDGED, saved.getStatus());
        verify(audit).record(DISPATCHER, AuditEntityType.INCIDENT, incident.getIncidentId(), "STATUS", "OPEN", "ACKNOWLEDGED");
        assertEquals(1, incidentEvents.size());
        assertEquals(FleetEventType.INCIDENT_REPORTED, incidentEvents.get(0).getType());
        assertSame(saved, incidentEvents.get(0).getPayload());
    }

    @Test
    void respondingToAnIncidentThatIsAlreadyInProgressKeepsItsStatusAndWritesNoAuditEntry() {
        Incident incident = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.IN_PROGRESS);

        incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(), "Update: engineer on board");

        assertEquals(IncidentStatus.IN_PROGRESS, incident.getStatus());
        assertEquals("Update: engineer on board", incident.getResponse());
    }

    @Test
    void respondingToAnOpenHelpRequestAcknowledgesItSoTheReminderStops() {
        AssistanceRequest request = requestAsOperator(AssistanceType.TOWING);

        incidentService.respondToRequest(request.getRequestId(), request.getVersion(), "Tug assigned");

        assertEquals("Tug assigned", request.getResponse());
        assertEquals(IncidentStatus.ACKNOWLEDGED, request.getStatus());
        verify(audit).record(DISPATCHER, AuditEntityType.ASSISTANCE_REQUEST, request.getRequestId(), "STATUS", "OPEN", "ACKNOWLEDGED");
    }

    @Test
    void aResponseIsRequiredAndLimitedInLength() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.LOW);
        AssistanceRequest request = requestAsOperator(AssistanceType.OTHER);

        assertField("response", () -> incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(), " "));
        assertField("response", () -> incidentService.respondToRequest(request.getRequestId(), request.getVersion(), null));
        assertField("response", () -> incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(),
                "x".repeat(IncidentService.MAX_TEXT_LENGTH + 1)));
        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertNoAudit();
    }

    // --- status (FR-50, FR-52) -----------------------------------------------------------------------

    @Test
    void everyStatusChangeIsAuditedWithOldAndNewStatus() {
        Incident incident = reportAsOperator(IncidentType.MEDICAL, IncidentSeverity.CRITICAL);

        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.ACKNOWLEDGED);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.IN_PROGRESS);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.RESOLVED);

        int id = incident.getIncidentId();
        verify(audit).record(DISPATCHER, AuditEntityType.INCIDENT, id, "STATUS", "OPEN", "ACKNOWLEDGED");
        verify(audit).record(DISPATCHER, AuditEntityType.INCIDENT, id, "STATUS", "ACKNOWLEDGED", "IN_PROGRESS");
        verify(audit).record(DISPATCHER, AuditEntityType.INCIDENT, id, "STATUS", "IN_PROGRESS", "RESOLVED");
    }

    @Test
    void anyStatusCanBeChosenSoStepsMayBeSkippedAndGoBackwards() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.LOW);

        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.IN_PROGRESS);
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.OPEN);

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
    }

    @Test
    void resolvingStampsTheTimeAndResolvesTheAlertOfTheIncident() {
        Incident first = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        Incident second = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        assertNull(first.getResolvedAt());

        incidentService.updateIncidentStatus(first.getIncidentId(), first.getVersion(), IncidentStatus.RESOLVED);

        assertTrue(first.getResolvedAt() != null);
        Alert firstAlert = alertStartingWith("Incident #1 ").orElseThrow();
        assertEquals(AlertStatus.RESOLVED, firstAlert.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, firstAlert.getResolutionNote());
        assertEquals(AlertStatus.OPEN, alertStartingWith("Incident #2 ").orElseThrow().getStatus(), "the other incident's alert stays");
        assertEquals(IncidentStatus.OPEN, second.getStatus());
    }

    @Test
    void resolvingHelpRequest12DoesNotResolveTheAlertOfHelpRequest1() {
        for (int i = 0; i < 12; i++) {
            requestAsOperator(AssistanceType.TOWING);
        }
        AssistanceRequest first = storedRequests.get(0);
        AssistanceRequest twelfth = storedRequests.get(11);

        incidentService.updateRequestStatus(twelfth.getRequestId(), twelfth.getVersion(), IncidentStatus.RESOLVED);

        assertEquals(AlertStatus.RESOLVED, alertStartingWith("Help request #12 ").orElseThrow().getStatus());
        assertEquals(AlertStatus.OPEN, alertStartingWith("Help request #1 ").orElseThrow().getStatus());
        assertNull(first.getClosedAt());
        assertTrue(twelfth.getClosedAt() != null);
    }

    @Test
    void aResolvedRecordCannotBeChangedOrAnsweredAndTheSameStatusIsRejected() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.LOW);
        assertField("status", () -> incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.OPEN));
        incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.RESOLVED);

        assertField("status", () -> incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.OPEN));
        assertField("status", () -> incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(), "Late"));
        AssistanceRequest request = requestAsOperator(AssistanceType.OTHER);
        incidentService.updateRequestStatus(request.getRequestId(), request.getVersion(), IncidentStatus.RESOLVED);
        assertField("status", () -> incidentService.updateRequestStatus(request.getRequestId(), request.getVersion(), IncidentStatus.IN_PROGRESS));
        assertField("status", () -> incidentService.respondToRequest(request.getRequestId(), request.getVersion(), "Late"));
    }

    @Test
    void aMissingStatusAndAnUnknownRecordAreRejected() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.LOW);

        assertField("status", () -> incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), null));
        assertField("status", () -> incidentService.updateRequestStatus(1, 0, null));
        assertField("incidentId", () -> incidentService.updateIncidentStatus(99, 0, IncidentStatus.RESOLVED));
        assertField("incidentId", () -> incidentService.respondToIncident(99, 0, "x"));
        assertField("requestId", () -> incidentService.updateRequestStatus(99, 0, IncidentStatus.RESOLVED));
        assertField("requestId", () -> incidentService.respondToRequest(99, 0, "x"));
    }

    // --- assign --------------------------------------------------------------------------------------

    @Test
    void aRequestCanBeAssignedToAnActiveDispatcher() {
        AssistanceRequest request = requestAsOperator(AssistanceType.ESCORT);

        AssistanceRequest saved = incidentService.assign(request.getRequestId(), request.getVersion(), OTHER_DISPATCHER.getUserId());

        assertSame(OTHER_DISPATCHER, saved.getAssignedTo());
        assertEquals(IncidentStatus.OPEN, saved.getStatus(), "assigning does not answer it");
    }

    @Test
    void onlyAnActiveDispatcherCanBeChosenAndNotForAResolvedRequest() {
        AssistanceRequest request = requestAsOperator(AssistanceType.ESCORT);

        assertField("dispatcherId", () -> incidentService.assign(request.getRequestId(), request.getVersion(), OPERATOR.getUserId()));
        assertField("dispatcherId", () -> incidentService.assign(request.getRequestId(), request.getVersion(), ADMIN.getUserId()));
        assertField("dispatcherId", () -> incidentService.assign(request.getRequestId(), request.getVersion(), 999));
        OTHER_DISPATCHER.setActive(false);
        assertField("dispatcherId", () -> incidentService.assign(request.getRequestId(), request.getVersion(), OTHER_DISPATCHER.getUserId()));
        OTHER_DISPATCHER.setActive(true);
        incidentService.updateRequestStatus(request.getRequestId(), request.getVersion(), IncidentStatus.RESOLVED);
        assertField("status", () -> incidentService.assign(request.getRequestId(), request.getVersion(), OTHER_DISPATCHER.getUserId()));
        assertNull(request.getAssignedTo());
    }

    // --- optimistic locking (FR-83) and roles (NFR-11) -----------------------------------------------

    @Test
    void aStaleCopyIsRejectedAndTheOtherChangeStands() {
        Incident incident = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        int seenByBoth = incident.getVersion();
        incidentService.respondToIncident(incident.getIncidentId(), seenByBoth, "First dispatcher");

        assertThrows(ConcurrentUpdateException.class,
                () -> incidentService.updateIncidentStatus(incident.getIncidentId(), seenByBoth, IncidentStatus.RESOLVED));
        assertThrows(ConcurrentUpdateException.class,
                () -> incidentService.respondToIncident(incident.getIncidentId(), seenByBoth, "Second"));
        assertEquals("First dispatcher", incident.getResponse());
        assertEquals(IncidentStatus.ACKNOWLEDGED, incident.getStatus());
    }

    @Test
    void aStaleHelpRequestCopyIsRejectedToo() {
        AssistanceRequest request = requestAsOperator(AssistanceType.TOWING);
        int seen = request.getVersion();
        incidentService.assign(request.getRequestId(), seen, DISPATCHER.getUserId());

        assertThrows(ConcurrentUpdateException.class, () -> incidentService.respondToRequest(request.getRequestId(), seen, "x"));
        assertThrows(ConcurrentUpdateException.class, () -> incidentService.updateRequestStatus(request.getRequestId(), seen, IncidentStatus.RESOLVED));
        assertThrows(ConcurrentUpdateException.class, () -> incidentService.assign(request.getRequestId(), seen, OTHER_DISPATCHER.getUserId()));
    }

    @Test
    void onlyDispatchersRespondAssignAndChangeStatus() {
        Incident incident = reportAsOperator(IncidentType.OTHER, IncidentSeverity.LOW);
        AssistanceRequest request = requestAsOperator(AssistanceType.OTHER);
        for (User other : List.of(ADMIN, OPERATOR)) {
            loginAs(other);
            assertThrows(AccessDeniedException.class, () -> incidentService.respondToIncident(incident.getIncidentId(), incident.getVersion(), "x"));
            assertThrows(AccessDeniedException.class, () -> incidentService.respondToRequest(request.getRequestId(), request.getVersion(), "x"));
            assertThrows(AccessDeniedException.class, () -> incidentService.updateIncidentStatus(incident.getIncidentId(), incident.getVersion(), IncidentStatus.RESOLVED));
            assertThrows(AccessDeniedException.class, () -> incidentService.updateRequestStatus(request.getRequestId(), request.getVersion(), IncidentStatus.RESOLVED));
            assertThrows(AccessDeniedException.class, () -> incidentService.assign(request.getRequestId(), request.getVersion(), DISPATCHER.getUserId()));
        }
        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertEquals(IncidentStatus.OPEN, request.getStatus());
        assertNoAudit();
    }
}
