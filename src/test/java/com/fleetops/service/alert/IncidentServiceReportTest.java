package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Reporting incidents and sending help requests (FR-45 to FR-47, FR-85, NFR-07). */
@Tag("unit")
class IncidentServiceReportTest extends IncidentServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    // --- incident (FR-45, FR-47) ---------------------------------------------------------------------

    @Test
    void anIncidentGetsThePositionTimeVesselAndReporterAutomatically() {
        loginAs(OPERATOR);

        Incident saved = incidentService.reportIncident(
                incidentDraft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "  Engine failure  "));

        assertEquals(1, saved.getIncidentId());
        assertSame(vessel, saved.getVessel());
        assertSame(OPERATOR, saved.getReportedBy());
        assertEquals(new GeoPoint(25, 55), saved.getLocation());
        assertTrue(saved.getReportedAt() != null);
        assertEquals(IncidentStatus.OPEN, saved.getStatus());
        assertEquals("Engine failure", saved.getDescription());
        assertEquals(IncidentType.MECHANICAL, saved.getIncidentType());
        assertEquals(IncidentSeverity.HIGH, saved.getSeverity());
    }

    @Test
    void theIncidentIsLinkedToTheActiveVoyage() {
        Voyage active = new Voyage(vessel, null, null, DISPATCHER, java.time.LocalDateTime.now());
        active.setVoyageId(5);
        Voyage finished = new Voyage(vessel, null, null, DISPATCHER, java.time.LocalDateTime.now());
        finished.setStatus(VoyageStatus.COMPLETED);
        when(voyages.findByVessel(vessel.getVesselId())).thenReturn(List.of(finished, active));
        loginAs(OPERATOR);

        Incident saved = incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "Noise"));

        assertSame(active, saved.getVoyage());
    }

    @Test
    void withoutAnActiveVoyageTheIncidentHasNone() {
        loginAs(OPERATOR);

        assertEquals(null, incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "Noise")).getVoyage());
    }

    @Test
    void theVesselComesFromTheAccountNotFromTheDraft() {
        loginAs(OPERATOR);
        Incident draft = incidentDraft(IncidentType.MEDICAL, IncidentSeverity.CRITICAL, "Injury");
        draft.setVessel(otherVessel);
        draft.setLocation(new GeoPoint(1, 1));

        Incident saved = incidentService.reportIncident(draft);

        assertSame(vessel, saved.getVessel());
        assertEquals(vessel.getPosition(), saved.getLocation());
    }

    @Test
    void aNewIncidentRaisesItsAlertInTheSameTransactionAndAnnouncesIt() {
        loginAs(OPERATOR);

        Incident saved = incidentService.reportIncident(incidentDraft(IncidentType.COLLISION_RISK, IncidentSeverity.CRITICAL, "Close contact"));

        assertEquals(1, storedAlerts.size());
        Alert alert = storedAlerts.get(0);
        assertEquals(AlertType.INCIDENT, alert.getType());
        assertEquals(AlertStatus.OPEN, alert.getStatus());
        assertEquals("Incident #1 from Aurora (COLLISION_RISK, CRITICAL)", alert.getMessage());
        assertSame(vessel, alert.getVessel());
        assertEquals(1, incidentEvents.size());
        assertEquals(FleetEventType.INCIDENT_REPORTED, incidentEvents.get(0).getType());
        assertSame(saved, incidentEvents.get(0).getPayload());
    }

    @Test
    void eachIncidentGetsItsOwnAlertEvenWhileTheFirstIsOpen() {
        loginAs(OPERATOR);

        incidentService.reportIncident(incidentDraft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine"));
        incidentService.reportIncident(incidentDraft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine again"));

        assertEquals(List.of("Incident #1 from Aurora (MECHANICAL, HIGH)", "Incident #2 from Aurora (MECHANICAL, HIGH)"),
                storedAlerts.stream().map(Alert::getMessage).toList());
    }

    @Test
    void aDisabledIncidentRuleStillSavesTheIncidentWithoutAnAlert() {
        storedRules.add(new com.fleetops.domain.model.AlertRule(AlertType.INCIDENT, null, false, AlertSeverity.WARNING, ADMIN));
        loginAs(OPERATOR);

        incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "Noise"));

        assertEquals(1, storedIncidents.size());
        assertTrue(storedAlerts.isEmpty());
    }

    @Test
    void invalidIncidentsAreRejectedAndNothingIsSaved() {
        loginAs(OPERATOR);

        assertField("incidentType", () -> incidentService.reportIncident(incidentDraft(null, IncidentSeverity.LOW, "x")));
        assertField("severity", () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, null, "x")));
        assertField("description", () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, null)));
        assertField("description", () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "   ")));
        assertField("description", () -> incidentService.reportIncident(
                incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x".repeat(IncidentService.MAX_TEXT_LENGTH + 1))));
        verify(incidents, never()).save(any());
        assertTrue(incidentEvents.isEmpty());
    }

    // --- help request (FR-46, FR-47) -----------------------------------------------------------------

    @Test
    void aHelpRequestIsSavedForTheOperatorsVesselAndRaisesAnAlert() {
        loginAs(OPERATOR);

        AssistanceRequest saved = incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, null));

        assertEquals(1, saved.getRequestId());
        assertSame(vessel, saved.getVessel());
        assertSame(OPERATOR, saved.getRequestedBy());
        assertEquals(AssistanceType.TOWING, saved.getAssistanceType());
        assertEquals(IncidentStatus.OPEN, saved.getStatus());
        assertEquals(null, saved.getIncident());
        assertTrue(saved.getCreatedAt() != null);
        assertEquals("Help request #1 from Aurora (TOWING)", storedAlerts.get(0).getMessage());
        assertEquals(AlertType.HELP_REQUEST, storedAlerts.get(0).getType());
        assertSame(saved, incidentEvents.get(0).getPayload());
    }

    @Test
    void aHelpRequestCanBeLinkedToAnIncidentOfTheSameVessel() {
        Incident incident = reportAsOperator(IncidentType.MECHANICAL, IncidentSeverity.HIGH);
        loginAs(OPERATOR);

        AssistanceRequest saved = incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, incident));

        assertSame(incident, saved.getIncident());
    }

    @Test
    void anIncidentOfAnotherVesselOrAnUnknownOneCannotBeLinked() {
        Incident foreign = new Incident(otherVessel, null, OPERATOR, IncidentType.OTHER, "Other ship", new GeoPoint(1, 1), IncidentSeverity.LOW);
        foreign.setIncidentId(77);
        storedIncidents.add(foreign);
        Incident unknown = new Incident();
        unknown.setIncidentId(99);
        loginAs(OPERATOR);

        assertField("incident", () -> incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, foreign)));
        assertField("incident", () -> incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, unknown)));
        assertTrue(storedRequests.isEmpty());
    }

    @Test
    void aHelpRequestNeedsAType() {
        loginAs(OPERATOR);

        assertField("assistanceType", () -> incidentService.requestAssistance(requestDraft(null, null)));
        assertTrue(storedRequests.isEmpty());
    }

    // --- operator account (FR-85) and roles (NFR-11) -------------------------------------------------

    @Test
    void anOperatorWithoutAVesselGetsAClearMessage() {
        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(null);
        loginAs(OPERATOR);

        ValidationException e = assertThrows(ValidationException.class,
                () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
        assertEquals("vessel", e.getField());
        assertTrue(e.getMessage().contains("not linked to a vessel"), e.getMessage());
        assertField("vessel", () -> incidentService.requestAssistance(requestDraft(AssistanceType.OTHER, null)));
    }

    @Test
    void anOperatorWithARetiredVesselGetsAClearMessage() {
        vessel.setStatus(VesselStatus.RETIRED);
        loginAs(OPERATOR);

        ValidationException e = assertThrows(ValidationException.class,
                () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
        assertTrue(e.getMessage().contains("retired"), e.getMessage());
        assertField("vessel", () -> incidentService.requestAssistance(requestDraft(AssistanceType.OTHER, null)));
        assertTrue(storedIncidents.isEmpty());
    }

    @Test
    void onlyVesselOperatorsReportAndRequest() {
        for (User other : List.of(ADMIN, DISPATCHER)) {
            loginAs(other);
            assertThrows(AccessDeniedException.class,
                    () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
            assertThrows(AccessDeniedException.class,
                    () -> incidentService.requestAssistance(requestDraft(AssistanceType.OTHER, null)));
        }
        loginAs(null);
        assertThrows(AuthenticationException.class,
                () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
        assertTrue(storedIncidents.isEmpty());
        assertTrue(storedRequests.isEmpty());
    }

    @Test
    void ifTheAlertCannotBeSavedNoEventIsAnnounced() {
        when(alertRepository.save(any(Alert.class))).thenThrow(new com.fleetops.exception.FleetOpsException("database problem"));
        loginAs(OPERATOR);

        assertThrows(com.fleetops.exception.FleetOpsException.class,
                () -> incidentService.reportIncident(incidentDraft(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
        assertTrue(incidentEvents.isEmpty());
    }
}
