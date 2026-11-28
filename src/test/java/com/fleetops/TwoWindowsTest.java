package com.fleetops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.sync.ChangePoller;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Two application contexts on one database, like two windows (two programs) on the same MySQL database: what
 * one changes reaches the other as an external event within about a second (FR-43, NFR-02), and the other
 * window's services do not repeat any work for it (no duplicate alerts, no duplicate audit entries; FR-44,
 * NFR-13). The poller runs for real here, on the H2 test database.
 */
@Tag("integration")
class TwoWindowsTest {

    private final TestDatabase db = TestDatabase.get();
    private final PasswordHasher hasher = new PasswordHasher(4);
    private final List<FleetEvent> seenByViewer = new CopyOnWriteArrayList<>();
    private AppContext viewer;
    private AppContext changer;
    private Vessel vessel;

    @BeforeEach
    void setUp() throws Exception {
        db.reset();
        HibernateUserRepository users = new HibernateUserRepository(db.sessionFactory());
        users.save(new User("dina", hasher.hash("pw"), "Dina Dispatcher", Role.DISPATCHER));
        users.save(new User("dave", hasher.hash("pw"), "Dave Dispatcher", Role.DISPATCHER));
        vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        FleetEventPublisher viewerEvents = new FleetEventPublisher();
        viewerEvents.subscribe(seenByViewer::add);
        viewer = new AppContext(db.databaseManager(), db.sessionFactory(), Clock.systemDefaultZone(), viewerEvents);
        changer = new AppContext(db.databaseManager(), db.sessionFactory(), Clock.systemDefaultZone(),
                new FleetEventPublisher());
        viewer.auth().login("dina", "pw");
        changer.auth().login("dave", "pw");
        viewer.startChangePolling();
        // the first reading is the baseline: give it a whole cycle, so it has certainly happened before a change
        Thread.sleep(ChangePoller.INTERVAL_MS + 200);
    }

    @AfterEach
    void tearDown() {
        viewer.close();
        changer.close();
    }

    private static boolean waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    private FleetEvent firstOf(FleetEventType type) {
        return seenByViewer.stream().filter(e -> e.getType() == type).findFirst().orElse(null);
    }

    @Test
    void aChatMessageSentInTheOtherWindowArrivesAsAnExternalEventWithTheMessage() throws Exception {
        changer.chat().send(vessel.getVesselId(), "Please report your position", null, null);

        assertTrue(waitFor(() -> firstOf(FleetEventType.CHAT_MESSAGE) != null),
                "the message reached the other window within five seconds");
        FleetEvent event = firstOf(FleetEventType.CHAT_MESSAGE);
        assertTrue(event.isExternal());
        ChatMessage message = (ChatMessage) event.getPayload();
        assertEquals("Please report your position", message.getBody());
        assertEquals("dave", message.getSender().getUsername());
        assertEquals(vessel.getVesselId(), message.getVessel().getVesselId());
    }

    @Test
    void anAlertRaisedInTheOtherWindowIsAnnouncedOnceAndNotRaisedAgain() throws Exception {
        changer.alerts().raise(new com.fleetops.domain.model.Alert(AlertType.LOW_FUEL,
                com.fleetops.domain.enums.AlertSeverity.WARNING, "Fuel is low", vessel));

        assertTrue(waitFor(() -> firstOf(FleetEventType.ALERT_RAISED) != null));
        Thread.sleep(2200);
        assertEquals(1, seenByViewer.stream().filter(e -> e.getType() == FleetEventType.ALERT_RAISED).count(),
                "one change gives one event, not one per second");
        assertTrue(seenByViewer.stream().allMatch(FleetEvent::isExternal),
                "the viewer's own services published nothing");
        assertEquals(1, db.countUnchecked("alerts"));
    }

    @Test
    void aVesselMovedInTheOtherWindowIsNotCheckedAgainByThisWindowsConflictDetection() throws Exception {
        User admin = new HibernateUserRepository(db.sessionFactory())
                .save(new User("ada", hasher.hash("pw"), "Ada Admin", Role.ADMINISTRATOR));
        new HibernateRestrictedAreaRepository(db.sessionFactory()).save(new RestrictedArea("Danger", "test",
                RiskLevel.HIGH, admin, List.of(TestData.point(24, 54), TestData.point(24, 56), TestData.point(26, 56),
                        TestData.point(26, 54))));
        HibernateVesselRepository vessels = new HibernateVesselRepository(db.sessionFactory());
        Vessel moved = vessels.findById(vessel.getVesselId()).orElseThrow();
        moved.setFuelCurrentT(moved.getFuelCurrentT() - 1);
        vessels.save(moved);

        assertTrue(waitFor(() -> firstOf(FleetEventType.VESSEL_MOVED) != null));
        Thread.sleep(500);
        assertTrue(firstOf(FleetEventType.VESSEL_MOVED).isExternal());
        assertEquals(0, db.countUnchecked("alerts"),
                "the vessel is inside the area, but the window that moved it does the check, not this one");

        // control: the same event from a service of this window would raise the alert
        viewer.conflicts().onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, moved));
        assertEquals(1, db.countUnchecked("alerts"));
        assertEquals(0, db.countUnchecked("audit_log"), "no audit entry is written by a reload");
    }

    @Test
    void pollingFollowsTheSessionStartedOnceAndStoppedAtLogoutAndOnClose() throws Exception {
        assertTrue(viewer.isPollingChanges());
        viewer.startChangePolling();
        assertEquals(1, pollerThreads(), "starting twice does not start a second poller");

        viewer.logout();

        assertFalse(viewer.isPollingChanges());
        assertTrue(waitFor(() -> pollerThreads() == 0), "the poller thread ended with the session");

        viewer.startChangePolling();
        assertTrue(viewer.isPollingChanges(), "the next session polls again");
        viewer.close();
        assertFalse(viewer.isPollingChanges());
        assertTrue(waitFor(() -> pollerThreads() == 0));
        assertNotNull(viewer.events());
    }

    private static int pollerThreads() {
        return (int) Thread.getAllStackTraces().keySet().stream()
                .filter(t -> "fleetops-change-poller".equals(t.getName()) && t.isAlive()).count();
    }
}
