package com.fleetops.ui.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.sync.ChangePoller;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.ChatThread;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The Operator scenarios of row 20 on the real services and an H2 database, with an Operator window and a
 * Dispatcher window (two application contexts, both polling for each other's changes): what the operator reports,
 * requests and updates reaches the Dispatcher without a reload; what the Dispatcher answers reaches the operator;
 * and an operator never sees or touches another vessel (FR-45 to FR-51, FR-58, FR-60, FR-85, NFR-02, NFR-11).
 */
@Tag("integration")
class OperatorFlowIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private final PasswordHasher hasher = new PasswordHasher(4);
    private final List<FleetEvent> dispatcherSaw = new CopyOnWriteArrayList<>();
    private final List<FleetEvent> operatorSaw = new CopyOnWriteArrayList<>();
    private AppContext dispatcher;
    private AppContext operator;
    private AppContext otherOperator;
    private AppContext unlinkedOperator;
    private User operatorUser;
    private User otherOperatorUser;
    private User unlinkedUser;
    private Vessel iris;
    private Vessel lotus;

    @BeforeEach
    void setUp() throws Exception {
        db.reset();
        HibernateUserRepository users = new HibernateUserRepository(db.sessionFactory());
        users.save(new User("dina", hasher.hash("pw"), "Dina Dispatcher", Role.DISPATCHER));
        operatorUser = users.save(new User("omar", hasher.hash("pw"), "Omar Operator", Role.VESSEL_OPERATOR));
        otherOperatorUser = users.save(new User("olga", hasher.hash("pw"), "Olga Operator", Role.VESSEL_OPERATOR));
        unlinkedUser = users.save(new User("uma", hasher.hash("pw"), "Uma Operator", Role.VESSEL_OPERATOR));
        User planner = users.findAll().stream().filter(u -> u.getRole() == Role.DISPATCHER).findFirst().orElseThrow();

        HibernateVesselRepository vessels = new HibernateVesselRepository(db.sessionFactory());
        iris = TestData.saveVessel(db.sessionFactory(), "Iris");
        iris.setOperator(operatorUser);
        iris = vessels.save(iris);
        lotus = TestData.saveVessel(db.sessionFactory(), "Lotus");
        lotus.setOperator(otherOperatorUser);
        lotus = vessels.save(lotus);
        Port from = TestData.savePort(db.sessionFactory(), "Doha");
        Port to = TestData.savePort(db.sessionFactory(), "Muscat");
        Voyage voyage = TestData.saveVoyage(db.sessionFactory(), iris, from, to, planner);
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        voyage.setRouteStatus(RouteStatus.ROUTED);
        new HibernateVoyageRepository(db.sessionFactory()).save(voyage);

        FleetEventPublisher dispatcherEvents = new FleetEventPublisher();
        dispatcherEvents.subscribe(dispatcherSaw::add);
        FleetEventPublisher operatorEvents = new FleetEventPublisher();
        operatorEvents.subscribe(operatorSaw::add);
        dispatcher = context(dispatcherEvents, "dina");
        operator = context(operatorEvents, "omar");


        dispatcher.startChangePolling();
        operator.startChangePolling();
        // the first reading of a session is its baseline: give it a whole cycle
        Thread.sleep(ChangePoller.INTERVAL_MS + 200);
    }

    private AppContext context(FleetEventPublisher events, String username) {
        AppContext context = new AppContext(db.databaseManager(), db.sessionFactory(), Clock.systemDefaultZone(), events);
        context.auth().login(username, "pw");
        return context;
    }

    /** The second operator's window, opened only by the tests that need it (a login is slow by design, NFR-10). */
    private AppContext otherOperator() {
        if (otherOperator == null) {
            otherOperator = context(new FleetEventPublisher(), "olga");
        }
        return otherOperator;
    }

    /** The window of the account without a vessel, opened only by the test that needs it. */
    private AppContext unlinkedOperator() {
        if (unlinkedOperator == null) {
            unlinkedOperator = context(new FleetEventPublisher(), "uma");
        }
        return unlinkedOperator;
    }

    @AfterEach
    void tearDown() {
        for (AppContext context : new AppContext[] {dispatcher, operator, otherOperator, unlinkedOperator}) {
            if (context != null) {
                context.close();
            }
        }
    }

    private static boolean waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 120; i++) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    private static boolean saw(List<FleetEvent> events, FleetEventType type) {
        return events.stream().anyMatch(e -> e.getType() == type && e.isExternal());
    }

    // --- the operator reports, the Dispatcher sees it without a reload -------------------------------

    @Test
    void anIncidentReportedByTheOperatorReachesTheDispatcherWithoutAReload() throws Exception {
        Incident saved = operator.incidents().reportIncident(
                ReportDrafts.incident(IncidentType.MECHANICAL, IncidentSeverity.HIGH, "Unusual vibration in the main engine"));

        assertTrue(waitFor(() -> saw(dispatcherSaw, FleetEventType.INCIDENT_REPORTED) && saw(dispatcherSaw, FleetEventType.ALERT_RAISED)),
                "the Dispatcher window was told within a few seconds");
        assertEquals(iris.getVesselId(), saved.getVessel().getVesselId(), "the vessel comes from the account");
        assertEquals(iris.getPosition(), saved.getLocation(), "the position is added by the system (FR-45)");
        assertNotNull(saved.getReportedAt());
        List<Incident> seen = dispatcher.incidents().listIncidents(null, null, null);
        assertEquals(List.of(saved.getIncidentId()), seen.stream().map(Incident::getIncidentId).toList());
        assertTrue(dispatcher.alerts().listAlerts(AlertType.INCIDENT, null, iris.getVesselId(), null).size() == 1,
                "one alert for the dispatchers (FR-47), not two");
    }

    @Test
    void aHelpRequestWithANoteTurnsTheVesselBlueAndTheDispatchersChatShowsTheNote() throws Exception {
        AssistanceRequest request = AssistanceFlow.submit(operator.incidents(), operator.chat(), AssistanceType.TOWING,
                null, "Engine dead, drifting towards the shipping lane.");

        assertTrue(waitFor(() -> saw(dispatcherSaw, FleetEventType.CHAT_MESSAGE) && saw(dispatcherSaw, FleetEventType.ALERT_RAISED)));
        assertTrue(waitFor(() -> saw(dispatcherSaw, FleetEventType.INCIDENT_REPORTED)));
        MapSnapshot dispatcherMap = dispatcher.map().snapshot();
        assertEquals(VesselState.HELP_REQUESTED, dispatcherMap.vessel(iris.getVesselId()).state(), "the vessel turns blue");
        AssistanceRequest listed = dispatcher.incidents().listRequests(null, iris.getVesselId()).get(0);
        assertEquals(request.getRequestId(), listed.getRequestId());
        List<ChatMessage> history = dispatcher.chat().history(iris.getVesselId());
        List<ChatMessage> selected = ChatThread.select(history, CaseRow.of(listed), false);
        assertEquals(List.of("Engine dead, drifting towards the shipping lane."), selected.stream().map(ChatMessage::getBody).toList(),
                "the Dispatcher sees the note when the request is selected");
        assertEquals("omar", selected.get(0).getSender().getUsername());
        ChatMessage polled = dispatcherSaw.stream().filter(e -> e.getType() == FleetEventType.CHAT_MESSAGE).map(e -> (ChatMessage) e.getPayload())
                .findFirst().orElseThrow();
        assertEquals("Engine dead, drifting towards the shipping lane.", polled.getBody(), "the poller carries the real message");
    }

    @Test
    void aHelpRequestCanBeLinkedToAnIncidentOfTheOwnVesselOnly() throws Exception {
        Incident own = operator.incidents().reportIncident(ReportDrafts.incident(IncidentType.MEDICAL, IncidentSeverity.CRITICAL, "Injury"));
        Incident others = otherOperator().incidents().reportIncident(ReportDrafts.incident(IncidentType.OTHER, IncidentSeverity.LOW, "Noise"));

        AssistanceRequest linked = AssistanceFlow.submit(operator.incidents(), operator.chat(), AssistanceType.MEDICAL, own, "");
        assertEquals(own.getIncidentId(), linked.getIncident().getIncidentId());
        assertThrows(ValidationException.class,
                () -> AssistanceFlow.submit(operator.incidents(), operator.chat(), AssistanceType.MEDICAL, others, ""));
    }

    // --- the Dispatcher answers, the operator sees it -------------------------------------------------

    @Test
    void theDispatchersAnswerAndMessageReachTheOperatorWithoutAReload() throws Exception {
        AssistanceRequest request = AssistanceFlow.submit(operator.incidents(), operator.chat(), AssistanceType.FUEL_SUPPLY, null, "");
        AssistanceRequest waiting = dispatcher.incidents().listRequests(null, iris.getVesselId()).get(0);
        assertEquals(OperatorText.WAITING, OperatorText.response(CaseRow.of(operator.incidents().myRequests().get(0))));

        dispatcher.incidents().respondToRequest(waiting.getRequestId(), waiting.getVersion(), "Tanker is on its way, ETA two hours.");
        dispatcher.chat().send(iris.getVesselId(), "Please confirm your remaining fuel.", null, request.getRequestId());

        assertTrue(waitFor(() -> saw(operatorSaw, FleetEventType.CHAT_MESSAGE) && saw(operatorSaw, FleetEventType.INCIDENT_REPORTED)),
                "the Operator window was told within a few seconds");
        AssistanceRequest answered = operator.incidents().myRequests().get(0);
        assertEquals("Tanker is on its way, ETA two hours.", answered.getResponse());
        assertEquals(IncidentStatus.ACKNOWLEDGED, answered.getStatus(), "a response on an Open request acknowledges it");
        assertEquals("Tanker is on its way, ETA two hours.", OperatorText.response(CaseRow.of(answered)));
        ChatMessage fromDispatcher = operatorSaw.stream().filter(e -> e.getType() == FleetEventType.CHAT_MESSAGE)
                .map(e -> (ChatMessage) e.getPayload()).filter(m -> m.getSender().getRole() == Role.DISPATCHER).findFirst().orElseThrow();
        assertEquals("Please confirm your remaining fuel.", fromDispatcher.getBody());
        assertEquals(request.getRequestId(), fromDispatcher.getAssistanceRequest().getRequestId());
    }

    // --- progress update (FR-58) ------------------------------------------------------------------------

    @Test
    void aProgressUpdateOfTheOperatorShowsOnTheDispatchersMap() throws Exception {
        operator.voyages().updateProgress(new GeoPoint(27.0, 52.0), 9, 250, null, false);

        assertTrue(waitFor(() -> saw(dispatcherSaw, FleetEventType.VESSEL_MOVED)), "the Dispatcher's map was told");
        MapSnapshot.VesselMark mark = dispatcher.map().snapshot().vessel(iris.getVesselId());
        assertEquals(250, mark.fuelT(), 1e-9);
        assertEquals(9, mark.speedKnots(), 1e-9);
        assertEquals(new GeoPoint(27.0, 52.0), mark.position());
        assertEquals(VoyageStatus.IN_TRANSIT, operator.voyages().myActiveVoyage().orElseThrow().getStatus());
    }

    // --- the operator sees only the own vessel (FR-60, FR-48, NFR-11) ---------------------------------

    @Test
    void anOperatorSeesNoOtherVesselOnTheMapAndCannotReadOrWriteAnotherVesselsChat() {
        assertEquals(2, dispatcher.map().snapshot().vessels().size(), "the Dispatcher sees the fleet");
        MapSnapshot own = operator.map().snapshot();
        assertEquals(List.of(iris.getVesselId()), own.vessels().stream().map(MapSnapshot.VesselMark::vesselId).toList());
        assertNull(own.vessel(lotus.getVesselId()));

        assertThrows(AccessDeniedException.class, () -> operator.chat().history(lotus.getVesselId()));
        assertThrows(AccessDeniedException.class, () -> operator.chat().send(lotus.getVesselId(), "Hello", null, null));
        assertThrows(AccessDeniedException.class, () -> operator.vessels().vesselOfOperator(otherOperatorUser.getUserId()));
        assertEquals(iris.getVesselId(), operator.vessels().vesselOfOperator(operatorUser.getUserId()).getVesselId());
    }

    @Test
    void anOperatorSeesOnlyTheOwnReportsAndMessages() throws Exception {
        operator.incidents().reportIncident(ReportDrafts.incident(IncidentType.OTHER, IncidentSeverity.LOW, "Mine"));
        otherOperator().incidents().reportIncident(ReportDrafts.incident(IncidentType.OTHER, IncidentSeverity.LOW, "Theirs"));
        otherOperator().chat().send(lotus.getVesselId(), "Private to Lotus", null, null);

        assertEquals(List.of("Mine"), operator.incidents().myIncidents().stream().map(Incident::getDescription).toList());
        assertEquals(List.of("Theirs"), otherOperator().incidents().myIncidents().stream().map(Incident::getDescription).toList());
        assertTrue(operator.chat().history(iris.getVesselId()).isEmpty());
        assertTrue(operator.chat().messagesAfter(0).isEmpty(), "nor does the poller hand over another vessel's messages");
        assertEquals(1, dispatcher.chat().messagesAfter(0).size(), "the Dispatcher gets all");
    }

    @Test
    void theOperatorCannotUseDispatcherActions() {
        AlertService alerts = operator.alerts();
        assertThrows(AccessDeniedException.class, () -> alerts.listAlerts(null, null, null, null));
        assertThrows(AccessDeniedException.class, () -> operator.incidents().listIncidents(null, null, null));
        assertThrows(AccessDeniedException.class, () -> operator.simulation().start());
    }

    // --- FR-85 -------------------------------------------------------------------------------------------

    @Test
    void anAccountWithoutAVesselIsOfferedNothing() {
        assertNull(unlinkedOperator().vessels().vesselOfOperator(unlinkedUser.getUserId()));
        assertFalse(OperatorState.of(null).isReady());
        ValidationException e = assertThrows(ValidationException.class, () -> unlinkedOperator().incidents().myIncidents());
        assertTrue(e.getMessage().contains("not linked to a vessel"), e.getMessage());
        assertThrows(ValidationException.class, () -> unlinkedOperator().incidents()
                .reportIncident(ReportDrafts.incident(IncidentType.OTHER, IncidentSeverity.LOW, "x")));
        assertThrows(ValidationException.class, () -> unlinkedOperator().voyages().myActiveVoyage());
    }
}
