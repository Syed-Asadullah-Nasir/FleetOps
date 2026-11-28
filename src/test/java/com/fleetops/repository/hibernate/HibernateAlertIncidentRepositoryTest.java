package com.fleetops.repository.hibernate;

import static com.fleetops.repository.TestData.point;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class HibernateAlertIncidentRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateAlertRepository alerts;
    private HibernateIncidentRepository incidents;
    private HibernateAssistanceRequestRepository requests;
    private User dispatcher;
    private User operator;
    private Vessel aurora;
    private Vessel borealis;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        alerts = new HibernateAlertRepository(db.sessionFactory());
        incidents = new HibernateIncidentRepository(db.sessionFactory());
        requests = new HibernateAssistanceRequestRepository(db.sessionFactory());
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        operator = TestData.saveUser(db.sessionFactory(), "omar", Role.VESSEL_OPERATOR);
        aurora = TestData.saveVessel(db.sessionFactory(), "Aurora");
        borealis = TestData.saveVessel(db.sessionFactory(), "Borealis");
    }

    private Alert alert(Vessel vessel, String message, LocalDateTime createdAt) {
        Alert a = new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, message, vessel);
        a.setCreatedAt(createdAt);
        return alerts.save(a);
    }

    @Test
    void findOpenReturnsOpenAndAcknowledgedAlertsNewestFirst() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        Alert oldest = alert(aurora, "oldest", t);
        Alert resolved = alert(aurora, "resolved", t.plusMinutes(1));
        Alert acknowledged = alert(borealis, "acknowledged", t.plusMinutes(2));
        Alert newest = alert(borealis, "newest", t.plusMinutes(3));
        resolved.resolve(dispatcher, "done");
        alerts.save(resolved);
        acknowledged.acknowledge(dispatcher);
        alerts.save(acknowledged);

        List<Alert> open = alerts.findOpen();

        assertEquals(List.of("newest", "acknowledged", "oldest"), open.stream().map(Alert::getMessage).toList());
        assertEquals(AlertStatus.ACKNOWLEDGED, open.get(1).getStatus());
        assertEquals(newest.getAlertId(), open.get(0).getAlertId());
        assertEquals(oldest.getAlertId(), open.get(2).getAlertId());
    }

    @Test
    void findByVesselIncludesResolvedAlertsOfThatVesselOnly() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        Alert first = alert(aurora, "first", t);
        alert(borealis, "other vessel", t.plusMinutes(1));
        Alert second = alert(aurora, "second", t.plusMinutes(2));
        first.resolve(null, "auto-resolved");
        alerts.save(first);

        List<Alert> found = alerts.findByVessel(aurora.getVesselId());

        assertEquals(List.of(second.getAlertId(), first.getAlertId()), found.stream().map(Alert::getAlertId).toList());
        assertEquals(AlertStatus.RESOLVED, found.get(1).getStatus());
        assertEquals("auto-resolved", found.get(1).getResolutionNote());
        assertTrue(alerts.findByVessel(999).isEmpty());
    }

    @Test
    void alertsKeepTheirLinksToVesselAndHandler() {
        Alert a = alert(aurora, "linked", LocalDateTime.of(2026, 11, 20, 10, 0));
        a.acknowledge(dispatcher);
        alerts.save(a);

        Alert loaded = alerts.findOpen().get(0);

        assertEquals("Aurora", loaded.getVessel().getName());
        assertEquals("dina", loaded.getHandledBy().getUsername());
    }

    @Test
    void findOpenIncidentsSkipsResolvedOnesNewestFirst() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        Incident older = newIncident(t);
        Incident resolved = newIncident(t.plusMinutes(1));
        Incident inProgress = newIncident(t.plusMinutes(2));
        resolved.setStatus(IncidentStatus.RESOLVED);
        incidents.save(resolved);
        inProgress.setStatus(IncidentStatus.IN_PROGRESS);
        incidents.save(inProgress);

        List<Incident> open = incidents.findOpen();

        assertEquals(List.of(inProgress.getIncidentId(), older.getIncidentId()),
                open.stream().map(Incident::getIncidentId).toList());
        assertEquals(point(25.1, 56.1), open.get(0).getLocation());
        assertEquals("Aurora", open.get(0).getVessel().getName());
    }

    @Test
    void findIncidentsByVesselIsNewestFirstAndIncludesResolvedOnes() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        Incident first = newIncident(t);
        Incident other = incidents.save(new Incident(borealis, null, operator, IncidentType.MEDICAL, "Injury",
                point(25.2, 56.2), IncidentSeverity.LOW));
        Incident second = newIncident(t.plusMinutes(2));
        first.setStatus(IncidentStatus.RESOLVED);
        incidents.save(first);

        List<Incident> found = incidents.findByVessel(aurora.getVesselId());

        assertEquals(List.of(second.getIncidentId(), first.getIncidentId()),
                found.stream().map(Incident::getIncidentId).toList());
        assertEquals(List.of(other.getIncidentId()),
                incidents.findByVessel(borealis.getVesselId()).stream().map(Incident::getIncidentId).toList());
        assertEquals(List.of(), incidents.findByVessel(99_999));
    }

    private Incident newIncident(LocalDateTime reportedAt) {
        Incident i = new Incident(aurora, null, operator, IncidentType.MECHANICAL, "Engine", point(25.1, 56.1),
                IncidentSeverity.HIGH);
        i.setReportedAt(reportedAt);
        return incidents.save(i);
    }

    @Test
    void findOpenRequestsIsOldestFirstAndSkipsResolved() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        AssistanceRequest newer = newRequest(aurora, t.plusMinutes(5));
        AssistanceRequest oldest = newRequest(borealis, t);
        AssistanceRequest done = newRequest(aurora, t.plusMinutes(2));
        done.setStatus(IncidentStatus.RESOLVED);
        requests.save(done);

        List<AssistanceRequest> open = requests.findOpen();

        assertEquals(List.of(oldest.getRequestId(), newer.getRequestId()),
                open.stream().map(AssistanceRequest::getRequestId).toList());
    }

    @Test
    void findRequestsByVesselIsNewestFirstAndIncludesClosedOnes() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        AssistanceRequest first = newRequest(aurora, t);
        newRequest(borealis, t.plusMinutes(1));
        AssistanceRequest second = newRequest(aurora, t.plusMinutes(2));
        first.setStatus(IncidentStatus.RESOLVED);
        requests.save(first);

        List<AssistanceRequest> found = requests.findByVessel(aurora.getVesselId());

        assertEquals(List.of(second.getRequestId(), first.getRequestId()),
                found.stream().map(AssistanceRequest::getRequestId).toList());
        assertEquals(AssistanceType.TOWING, found.get(0).getAssistanceType());
    }

    private AssistanceRequest newRequest(Vessel vessel, LocalDateTime createdAt) {
        AssistanceRequest r = new AssistanceRequest(vessel, null, operator, AssistanceType.TOWING);
        r.setCreatedAt(createdAt);
        return requests.save(r);
    }
}
