package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Dispatcher's lists and the operator's own reports (FR-49, FR-51, FR-85). */
@Tag("unit")
class IncidentServiceListTest extends IncidentServiceFixture {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 1, 8, 0);

    private Incident incident(int id, com.fleetops.domain.model.Vessel on, IncidentSeverity severity, IncidentStatus status, int minute) {
        Incident incident = new Incident(on, null, OPERATOR, IncidentType.MECHANICAL, "Problem " + id, new GeoPoint(25, 55), severity);
        incident.setIncidentId(id);
        incident.setStatus(status);
        incident.setReportedAt(T.plusMinutes(minute));
        storedIncidents.add(incident);
        return incident;
    }

    private AssistanceRequest request(int id, com.fleetops.domain.model.Vessel on, IncidentStatus status, int minute) {
        AssistanceRequest request = new AssistanceRequest(on, null, OPERATOR, AssistanceType.TOWING);
        request.setRequestId(id);
        request.setStatus(status);
        request.setCreatedAt(T.plusMinutes(minute));
        storedRequests.add(request);
        return request;
    }

    private static List<Integer> ids(List<Incident> list) {
        return list.stream().map(Incident::getIncidentId).toList();
    }

    private static List<Integer> requestIds(List<AssistanceRequest> list) {
        return list.stream().map(AssistanceRequest::getRequestId).toList();
    }

    // --- Dispatcher (FR-49) --------------------------------------------------------------------------

    @Test
    void incidentsAreListedNewestFirstIncludingResolvedOnes() {
        incident(1, vessel, IncidentSeverity.LOW, IncidentStatus.OPEN, 0);
        incident(2, vessel, IncidentSeverity.HIGH, IncidentStatus.RESOLVED, 10);
        incident(3, otherVessel, IncidentSeverity.MEDIUM, IncidentStatus.IN_PROGRESS, 5);

        assertEquals(List.of(2, 3, 1), ids(incidentService.listIncidents(null, null, null)));
    }

    @Test
    void incidentsCanBeFilteredByStatusSeverityAndVessel() {
        incident(1, vessel, IncidentSeverity.LOW, IncidentStatus.OPEN, 0);
        incident(2, vessel, IncidentSeverity.HIGH, IncidentStatus.RESOLVED, 10);
        incident(3, otherVessel, IncidentSeverity.HIGH, IncidentStatus.OPEN, 5);

        assertEquals(List.of(1, 3).size(), incidentService.listIncidents(IncidentStatus.OPEN, null, null).size());
        assertEquals(List.of(2, 3), ids(incidentService.listIncidents(null, IncidentSeverity.HIGH, null)));
        assertEquals(List.of(2, 1), ids(incidentService.listIncidents(null, null, vessel.getVesselId())));
        assertEquals(List.of(3), ids(incidentService.listIncidents(IncidentStatus.OPEN, IncidentSeverity.HIGH, otherVessel.getVesselId())));
        assertEquals(List.of(), ids(incidentService.listIncidents(IncidentStatus.IN_PROGRESS, null, null)));
    }

    @Test
    void helpRequestsAreListedNewestFirstAndFilteredByStatusAndVessel() {
        request(1, vessel, IncidentStatus.OPEN, 0);
        request(2, otherVessel, IncidentStatus.RESOLVED, 10);
        request(3, vessel, IncidentStatus.ACKNOWLEDGED, 5);

        assertEquals(List.of(2, 3, 1), requestIds(incidentService.listRequests(null, null)));
        assertEquals(List.of(2), requestIds(incidentService.listRequests(IncidentStatus.RESOLVED, null)));
        assertEquals(List.of(3, 1), requestIds(incidentService.listRequests(null, vessel.getVesselId())));
        assertEquals(List.of(), requestIds(incidentService.listRequests(IncidentStatus.IN_PROGRESS, vessel.getVesselId())));
    }

    @Test
    void onlyDispatchersUseTheLists() {
        for (User other : List.of(ADMIN, OPERATOR)) {
            loginAs(other);
            assertThrows(AccessDeniedException.class, () -> incidentService.listIncidents(null, null, null));
            assertThrows(AccessDeniedException.class, () -> incidentService.listRequests(null, null));
        }
    }

    // --- Vessel Operator (FR-51, FR-85) --------------------------------------------------------------

    @Test
    void anOperatorSeesOnlyTheReportsOfTheOwnVesselWithStatusAndResponse() {
        Incident mine = incident(1, vessel, IncidentSeverity.LOW, IncidentStatus.ACKNOWLEDGED, 0);
        mine.setResponse("Tug is on its way");
        incident(2, otherVessel, IncidentSeverity.HIGH, IncidentStatus.OPEN, 5);
        AssistanceRequest myRequest = request(1, vessel, IncidentStatus.IN_PROGRESS, 0);
        myRequest.setResponse("Escort assigned");
        request(2, otherVessel, IncidentStatus.OPEN, 5);
        loginAs(OPERATOR);

        List<Incident> incidentList = incidentService.myIncidents();
        List<AssistanceRequest> requestList = incidentService.myRequests();

        assertEquals(List.of(1), ids(incidentList));
        assertEquals(IncidentStatus.ACKNOWLEDGED, incidentList.get(0).getStatus());
        assertEquals("Tug is on its way", incidentList.get(0).getResponse());
        assertEquals(List.of(1), requestIds(requestList));
        assertEquals("Escort assigned", requestList.get(0).getResponse());
    }

    @Test
    void anOperatorWithoutAnActiveVesselSeesAMessageInsteadOfReports() {
        loginAs(OPERATOR);
        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(null);
        assertThrows(ValidationException.class, () -> incidentService.myIncidents());
        assertThrows(ValidationException.class, () -> incidentService.myRequests());

        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(vessel);
        vessel.setStatus(VesselStatus.RETIRED);
        ValidationException e = assertThrows(ValidationException.class, () -> incidentService.myIncidents());
        assertTrue(e.getMessage().contains("retired"), e.getMessage());
    }

    @Test
    void onlyOperatorsUseTheirOwnLists() {
        for (User other : List.of(ADMIN, DISPATCHER)) {
            loginAs(other);
            assertThrows(AccessDeniedException.class, () -> incidentService.myIncidents());
            assertThrows(AccessDeniedException.class, () -> incidentService.myRequests());
        }
    }
}
