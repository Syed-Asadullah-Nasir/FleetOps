package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateAssistanceRequestRepository;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernateChatRepository;
import com.fleetops.repository.hibernate.HibernateIncidentRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Incidents, help requests, alerts and chat on the real schema (H2) with real Hibernate transactions:
 * an operator reports, a Dispatcher answers, the audit log and the alerts follow.
 */
@Tag("integration")
class IncidentsChatIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateIncidentRepository incidents;
    private HibernateAssistanceRequestRepository requests;
    private HibernateAlertRepository alertRepository;
    private HibernateAuditLogRepository auditLog;
    private HibernateChatRepository chatRepository;
    private HibernateVesselRepository vessels;
    private User dispatcher;
    private User operator;
    private User otherOperator;
    private Vessel vessel;
    private Vessel otherVessel;
    private AuthService auth;
    private IncidentService incidentService;
    private ChatService chat;
    private final List<FleetEvent> events = new ArrayList<>();

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        events.clear();
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        operator = TestData.saveUser(db.sessionFactory(), "omar", Role.VESSEL_OPERATOR);
        otherOperator = TestData.saveUser(db.sessionFactory(), "olga", Role.VESSEL_OPERATOR);
        vessels = new HibernateVesselRepository(db.sessionFactory());
        vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        vessel.setOperator(operator);
        vessel = vessels.save(vessel);
        otherVessel = TestData.saveVessel(db.sessionFactory(), "Borealis");
        otherVessel.setOperator(otherOperator);
        otherVessel = vessels.save(otherVessel);

        incidents = new HibernateIncidentRepository(db.sessionFactory());
        requests = new HibernateAssistanceRequestRepository(db.sessionFactory());
        alertRepository = new HibernateAlertRepository(db.sessionFactory());
        auditLog = new HibernateAuditLogRepository(db.sessionFactory());
        chatRepository = new HibernateChatRepository(db.sessionFactory());
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(operator);
        incidentService = incidentService(alertRepository);
        chat = new ChatService(chatRepository, vessels, incidents, requests, publisher(), auth);
    }

    private FleetEventPublisher publisher() {
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(events::add);
        return publisher;
    }

    private IncidentService incidentService(AlertRepository alertsToUse) {
        HibernateUnitOfWork work = new HibernateUnitOfWork(db.sessionFactory());
        FleetEventPublisher publisher = publisher();
        AuditService audit = new AuditService(auditLog, auth);
        AlertService alerts = new AlertService(alertsToUse, new JdbcSettingsRepository(db.databaseManager()), requests, audit,
                work, publisher, auth);
        return new IncidentService(incidents, requests, vessels, new HibernateVoyageRepository(db.sessionFactory()),
                new HibernateUserRepository(db.sessionFactory()), alerts, audit, work, publisher, auth);
    }

    private static Incident draft(IncidentType type, IncidentSeverity severity, String description) {
        Incident draft = new Incident();
        draft.setIncidentType(type);
        draft.setSeverity(severity);
        draft.setDescription(description);
        return draft;
    }

    private static AssistanceRequest requestDraft(AssistanceType type, Incident incident) {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(type);
        draft.setIncident(incident);
        return draft;
    }

    private List<Alert> alerts(AlertType type) {
        return alertRepository.findByVessel(vessel.getVesselId()).stream().filter(a -> a.getType() == type).toList();
    }

    @Test
    void anIncidentIsStoredWithPositionAndTimeAndItsAlertInTheSameTransaction() {
        Incident saved = incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));

        Incident stored = incidents.findById(saved.getIncidentId()).orElseThrow();
        assertEquals(new GeoPoint(25.0, 55.0), stored.getLocation());
        assertEquals("omar", stored.getReportedBy().getUsername());
        assertEquals(vessel.getVesselId(), stored.getVessel().getVesselId());
        assertEquals(IncidentStatus.OPEN, stored.getStatus());
        assertTrue(stored.getReportedAt() != null);
        List<Alert> alerts = alerts(AlertType.INCIDENT);
        assertEquals(1, alerts.size());
        assertEquals("Incident #" + saved.getIncidentId() + " from Aurora (MECHANICAL, HIGH)", alerts.get(0).getMessage());
        assertEquals(AlertStatus.OPEN, alerts.get(0).getStatus());
        assertEquals(FleetEventType.INCIDENT_REPORTED, events.stream().map(FleetEvent::getType)
                .filter(t -> t == FleetEventType.INCIDENT_REPORTED).findFirst().orElseThrow());
    }

    @Test
    void ifTheAlertCannotBeSavedTheIncidentIsRolledBack() {
        AlertRepository failing = new HibernateAlertRepository(db.sessionFactory()) {
            @Override
            public Alert save(Alert alert) {
                throw new FleetOpsException("disk full");
            }
        };

        assertThrows(FleetOpsException.class,
                () -> incidentService(failing).reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure")));

        assertEquals(0, db.countUnchecked("incidents"), "NFR-07: no incident without its alert");
        assertEquals(0, db.countUnchecked("alerts"));
        assertTrue(events.isEmpty());
    }

    @Test
    void aSecondIncidentGetsItsOwnAlertAndHelpRequestsToo() {
        incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));
        incidentService.reportIncident(draft(IncidentType.MEDICAL, IncidentSeverity.CRITICAL, "Injury"));
        incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, null));
        incidentService.requestAssistance(requestDraft(AssistanceType.MEDICAL, null));

        assertEquals(2, alerts(AlertType.INCIDENT).size());
        assertEquals(2, alerts(AlertType.HELP_REQUEST).size());
    }

    @Test
    void aHelpRequestLinkedToAnIncidentIsStoredWithTheLink() {
        Incident incident = incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));

        AssistanceRequest saved = incidentService.requestAssistance(requestDraft(AssistanceType.TOWING, incident));

        AssistanceRequest stored = requests.findById(saved.getRequestId()).orElseThrow();
        assertEquals(incident.getIncidentId(), stored.getIncident().getIncidentId());
        assertEquals(AssistanceType.TOWING, stored.getAssistanceType());
    }

    @Test
    void theDispatcherAnswersAndTheStatusHistoryIsInTheAuditLogAndTheAlertIsResolved() {
        Incident reported = incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));
        when(auth.currentUser()).thenReturn(dispatcher);
        Incident seen = incidentService.listIncidents(IncidentStatus.OPEN, null, null).get(0);

        incidentService.respondToIncident(seen.getIncidentId(), seen.getVersion(), "Tug is on its way");
        Incident acknowledged = incidents.findById(seen.getIncidentId()).orElseThrow();
        incidentService.updateIncidentStatus(acknowledged.getIncidentId(), acknowledged.getVersion(), IncidentStatus.IN_PROGRESS);
        Incident inProgress = incidents.findById(seen.getIncidentId()).orElseThrow();
        incidentService.updateIncidentStatus(inProgress.getIncidentId(), inProgress.getVersion(), IncidentStatus.RESOLVED);

        Incident resolved = incidents.findById(reported.getIncidentId()).orElseThrow();
        assertEquals(IncidentStatus.RESOLVED, resolved.getStatus());
        assertEquals("Tug is on its way", resolved.getResponse());
        assertTrue(resolved.getResolvedAt() != null);
        List<AuditLog> history = auditLog.findByEntity(AuditEntityType.INCIDENT, reported.getIncidentId());
        assertEquals(List.of("OPEN>ACKNOWLEDGED", "ACKNOWLEDGED>IN_PROGRESS", "IN_PROGRESS>RESOLVED"),
                history.stream().map(l -> l.getOldValue() + ">" + l.getNewValue()).toList());
        assertTrue(history.stream().allMatch(l -> l.getUser().getUsername().equals("dina") && l.getLoggedAt() != null));
        Alert alert = alerts(AlertType.INCIDENT).get(0);
        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, alert.getResolutionNote());
    }

    @Test
    void aStaleCopyOfAnIncidentIsRejected() {
        incidentService.reportIncident(draft(IncidentType.OTHER, IncidentSeverity.LOW, "Noise"));
        when(auth.currentUser()).thenReturn(dispatcher);
        Incident copyOfFirstDispatcher = incidentService.listIncidents(null, null, null).get(0);
        Incident copyOfSecondDispatcher = incidentService.listIncidents(null, null, null).get(0);

        incidentService.respondToIncident(copyOfFirstDispatcher.getIncidentId(), copyOfFirstDispatcher.getVersion(), "First");

        assertThrows(ConcurrentUpdateException.class, () -> incidentService.updateIncidentStatus(
                copyOfSecondDispatcher.getIncidentId(), copyOfSecondDispatcher.getVersion(), IncidentStatus.RESOLVED));
        assertEquals(IncidentStatus.ACKNOWLEDGED, incidents.findById(copyOfFirstDispatcher.getIncidentId()).orElseThrow().getStatus());
    }

    @Test
    void anAssignedAndAnsweredHelpRequestIsStoredAndStopsBeingOpenForTheReminder() {
        AssistanceRequest sent = incidentService.requestAssistance(requestDraft(AssistanceType.ESCORT, null));
        when(auth.currentUser()).thenReturn(dispatcher);
        AssistanceRequest seen = incidentService.listRequests(null, vessel.getVesselId()).get(0);

        AssistanceRequest assigned = incidentService.assign(seen.getRequestId(), seen.getVersion(), dispatcher.getUserId());
        incidentService.respondToRequest(assigned.getRequestId(), assigned.getVersion(), "Escort assigned");

        AssistanceRequest stored = requests.findById(sent.getRequestId()).orElseThrow();
        assertEquals("dina", stored.getAssignedTo().getUsername());
        assertEquals(IncidentStatus.ACKNOWLEDGED, stored.getStatus());
        assertEquals(0, requests.findOpen().stream().filter(r -> r.getStatus() == IncidentStatus.OPEN).count());
        assertEquals(List.of("OPEN>ACKNOWLEDGED"), auditLog.findByEntity(AuditEntityType.ASSISTANCE_REQUEST, sent.getRequestId())
                .stream().map(l -> l.getOldValue() + ">" + l.getNewValue()).toList());
    }

    @Test
    void theOperatorSeesTheOwnReportsWithTheDispatchersResponsesAndNobodyElses() {
        Incident mine = incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));
        when(auth.currentUser()).thenReturn(otherOperator);
        incidentService.reportIncident(draft(IncidentType.MEDICAL, IncidentSeverity.LOW, "Other ship"));
        when(auth.currentUser()).thenReturn(dispatcher);
        incidentService.respondToIncident(mine.getIncidentId(), mine.getVersion(), "Tug is on its way");

        when(auth.currentUser()).thenReturn(operator);
        List<Incident> own = incidentService.myIncidents();

        assertEquals(1, own.size());
        assertEquals("Tug is on its way", own.get(0).getResponse());
        assertEquals(IncidentStatus.ACKNOWLEDGED, own.get(0).getStatus());
        assertEquals(0, incidentService.myRequests().size());
    }

    @Test
    void dispatcherAndOperatorChatInTheContextOfAnIncidentAndOtherVesselsAreOffLimits() {
        Incident incident = incidentService.reportIncident(draft(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Engine failure"));
        chat.send(vessel.getVesselId(), "Engine is dead, drifting", incident.getIncidentId(), null);
        when(auth.currentUser()).thenReturn(dispatcher);
        chat.send(vessel.getVesselId(), "Tug on its way, ETA two hours", incident.getIncidentId(), null);
        chat.send(otherVessel.getVesselId(), "Unrelated message", null, null);

        when(auth.currentUser()).thenReturn(operator);
        List<ChatMessage> history = chat.history(vessel.getVesselId());

        assertEquals(List.of("Engine is dead, drifting", "Tug on its way, ETA two hours"), history.stream().map(ChatMessage::getBody).toList());
        assertEquals(List.of("omar", "dina"), history.stream().map(m -> m.getSender().getUsername()).toList());
        assertTrue(history.stream().allMatch(m -> m.getIncident().getIncidentId() == incident.getIncidentId() && m.getSentAt() != null));
        assertThrows(AccessDeniedException.class, () -> chat.history(otherVessel.getVesselId()));
        assertThrows(AccessDeniedException.class, () -> chat.send(otherVessel.getVesselId(), "x", null, null));
        assertEquals(3, db.countUnchecked("chat_messages"));
        assertEquals(3, events.stream().filter(e -> e.getType() == FleetEventType.CHAT_MESSAGE).count(),
                "every stored message was announced, the unrelated one included");
    }
}
