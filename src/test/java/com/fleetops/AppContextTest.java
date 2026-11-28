package com.fleetops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.voyage.ConflictDetectionService;
import com.fleetops.service.voyage.VoyageService;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The start-up wiring on the real schema (H2): subscriptions, paused clock, heartbeat, shutdown. */
@Tag("integration")
class AppContextTest {

    private static final String CLOCK_THREAD = "fleetops-clock";

    private final TestDatabase db = TestDatabase.get();
    private final PasswordHasher hasher = new PasswordHasher(4);
    private RecordingPublisher publisher;
    private AppContext context;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        publisher = new RecordingPublisher();
        context = new AppContext(db.databaseManager(), db.sessionFactory(), Clock.systemDefaultZone(), publisher);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    void voyageServiceAndConflictDetectionAreSubscribedToThePublisher() {
        assertTrue(publisher.subscribed.stream().anyMatch(l -> l instanceof VoyageService));
        assertTrue(publisher.subscribed.stream().anyMatch(l -> l instanceof ConflictDetectionService));
        assertSame(publisher, context.events());
        assertSame(context.voyages(), publisher.subscribed.stream().filter(l -> l instanceof VoyageService)
                .findFirst().orElseThrow());
    }

    @Test
    void clockIsPausedAtStartUpAndAfterStart() {
        assertFalse(context.simulation().isRunning());

        context.start();

        assertFalse(context.simulation().isRunning());
    }

    @Test
    void startRunsTheHeartbeatOnceAndCloseStopsIt() throws InterruptedException {
        int before = clockThreads();

        context.start();
        context.start();
        assertEquals(before + 1, clockThreads());

        context.close();
        assertTrue(waitUntilClockThreads(before));
    }

    @Test
    void closeCanBeCalledTwice() {
        context.start();

        context.close();
        context.close();
    }

    @Test
    void emptySystemNeedsTheFirstAdministratorWhoCanThenLogIn() {
        assertTrue(context.bootstrap().isNeeded());

        context.bootstrap().createFirstAdministrator("boss", "first-pw", "first-pw");

        assertFalse(context.bootstrap().isNeeded());
        User user = context.auth().login("boss", "first-pw");
        assertEquals(Role.ADMINISTRATOR, user.getRole());
        assertEquals(1, db.countUnchecked("audit_log"));
    }

    @Test
    void logoutPausesADispatchersRunningClockAndLogsOut() {
        new HibernateUserRepository(db.sessionFactory())
                .save(new User("dina", hasher.hash("dina-pw"), "Dina Dispatcher", Role.DISPATCHER));
        context.auth().login("dina", "dina-pw");
        context.simulation().start();
        assertTrue(context.simulation().isRunning());

        context.logout();

        assertFalse(context.simulation().isRunning());
        assertNull(context.auth().currentUser());
    }

    @Test
    void logoutWithoutARunningClockJustLogsOut() {
        new HibernateUserRepository(db.sessionFactory())
                .save(new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR));
        context.auth().login("ada", "ada-pw");

        context.logout();

        assertNull(context.auth().currentUser());
    }

    @Test
    void mapServiceIsWiredAndShowsAnEmptySystem() {
        new HibernateUserRepository(db.sessionFactory())
                .save(new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR));
        context.auth().login("ada", "ada-pw");

        MapSnapshot snapshot = context.map().snapshot();

        assertEquals(MapSnapshot.empty(), snapshot);
    }

    @Test
    void closeStopsADispatchersRunningClock() {
        new HibernateUserRepository(db.sessionFactory())
                .save(new User("dina", hasher.hash("dina-pw"), "Dina Dispatcher", Role.DISPATCHER));
        context.auth().login("dina", "dina-pw");
        context.simulation().start();

        context.close();

        assertFalse(context.simulation().isRunning());
    }

    private static int clockThreads() {
        return (int) Thread.getAllStackTraces().keySet().stream()
                .filter(t -> CLOCK_THREAD.equals(t.getName()) && t.isAlive()).count();
    }

    private static boolean waitUntilClockThreads(int expected) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (clockThreads() <= expected) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    /** Remembers who subscribed. */
    private static final class RecordingPublisher extends FleetEventPublisher {
        final List<FleetEventListener> subscribed = new ArrayList<>();

        @Override
        public void subscribe(FleetEventListener listener) {
            subscribed.add(listener);
            super.subscribe(listener);
        }
    }

    @Test
    void theAdministratorScreenGetsTheServicesOfTheContext() {
        com.fleetops.ui.admin.AdminServices services = Main.adminServices(context);

        assertSame(context.users(), services.users());
        assertSame(context.areas(), services.areas());
        assertSame(context.settings(), services.settings());
        assertSame(context.reports(), services.reports());
        assertSame(context.map(), services.map());
        assertSame(context.events(), services.events());
    }

    @Test
    void theOperatorScreenGetsTheServicesOfTheContext() {
        com.fleetops.ui.operator.OperatorServices services = Main.operatorServices(context);

        assertSame(context.vessels(), services.vessels());
        assertSame(context.voyages(), services.voyages());
        assertSame(context.fuel(), services.fuel());
        assertSame(context.incidents(), services.incidents());
        assertSame(context.chat(), services.chat());
        assertSame(context.map(), services.map());
        assertSame(context.events(), services.events());
    }

    @Test
    void aVesselOperatorGetsTheOperatorConsoleNotTheWelcomePage() throws Exception {
        new HibernateUserRepository(db.sessionFactory())
                .save(new User("omar", hasher.hash("omar-pw"), "Omar Operator", Role.VESSEL_OPERATOR));
        User operator = context.auth().login("omar", "omar-pw");
        javax.swing.JComponent[] screen = new javax.swing.JComponent[1];

        javax.swing.SwingUtilities.invokeAndWait(() -> screen[0] = Main.roleViews(context).create(Role.VESSEL_OPERATOR, operator));

        assertTrue(screen[0] instanceof com.fleetops.ui.operator.OperatorConsole);
    }

    @Test
    void theDispatcherScreenGetsTheServicesOfTheContext() {
        com.fleetops.ui.dispatcher.DispatcherServices services = Main.dispatcherServices(context);

        assertSame(context.voyages(), services.voyages());
        assertSame(context.vessels(), services.vessels());
        assertSame(context.ports(), services.ports());
        assertSame(context.alerts(), services.alerts());
        assertSame(context.simulation(), services.simulation());
        assertSame(context.map(), services.map());
        assertSame(context.reports(), services.reports());
        assertSame(context.events(), services.events());
    }
}
