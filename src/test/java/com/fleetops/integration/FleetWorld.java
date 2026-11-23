package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.testsupport.MutableClock;
import java.io.File;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The whole application on the H2 test database, for integration tests: the TA's adjusted fleet file is imported
 * through the real {@code ImportService}, and every "window" is a real {@link AppContext} with its own event
 * publisher, as two programs on one MySQL database would be. All windows share one {@link MutableClock}, so no
 * test depends on the real time.
 *
 * <p>Accounts (password {@value #PASSWORD} for all): Administrators {@code ada} and {@code alan}, Dispatchers
 * {@code dina} and {@code dave}, Vessel Operators {@code olga} (linked to MV-3 Cygnus) and {@code omar} (linked
 * to MV-11 Kite).
 */
public final class FleetWorld implements AutoCloseable {

    /** The password of every account of the fixture. */
    public static final String PASSWORD = "pw";

    /** The fixed start time of the shared clock. */
    public static final LocalDateTime START = LocalDateTime.of(2026, 12, 1, 8, 0);

    private final TestDatabase db = TestDatabase.get();
    private final MutableClock clock = new MutableClock(START);
    private final List<AppContext> windows = new ArrayList<>();

    private FleetWorld() {
    }

    /**
     * Resets the database and builds the fixture.
     *
     * @return the fixture, with the fleet imported and both operators linked
     * @throws SQLException if the database cannot be reset
     */
    public static FleetWorld create() throws SQLException {
        FleetWorld world = new FleetWorld();
        world.db.reset();
        PasswordHasher hasher = new PasswordHasher(4);
        HibernateUserRepository users = new HibernateUserRepository(world.db.sessionFactory());
        users.save(new User("ada", hasher.hash(PASSWORD), "Ada Admin", Role.ADMINISTRATOR));
        users.save(new User("alan", hasher.hash(PASSWORD), "Alan Admin", Role.ADMINISTRATOR));
        users.save(new User("dina", hasher.hash(PASSWORD), "Dina Dispatcher", Role.DISPATCHER));
        users.save(new User("dave", hasher.hash(PASSWORD), "Dave Dispatcher", Role.DISPATCHER));
        users.save(new User("olga", hasher.hash(PASSWORD), "Olga Operator", Role.VESSEL_OPERATOR));
        users.save(new User("omar", hasher.hash(PASSWORD), "Omar Operator", Role.VESSEL_OPERATOR));
        AppContext admin = world.open("ada");
        String summary = admin.imports().importFleet(new File("data/fleet_adjusted.json"), "skip");
        assertTrue(summary.contains("15"), summary);
        admin.vessels().assignOperator(world.vessel("MV-3").getVesselId(), world.user("olga").getUserId());
        admin.vessels().assignOperator(world.vessel("MV-11").getVesselId(), world.user("omar").getUserId());
        return world;
    }

    /**
     * Opens a new window and logs the user in.
     *
     * @param username the account of the fixture
     * @return the window; closed by {@link #close()}
     */
    public AppContext open(String username) {
        AppContext window = new AppContext(db.databaseManager(), db.sessionFactory(), clock, new FleetEventPublisher());
        window.auth().login(username, PASSWORD);
        windows.add(window);
        return window;
    }

    /** @return the clock all windows share */
    public MutableClock clock() {
        return clock;
    }

    /** @return the test database */
    public TestDatabase db() {
        return db;
    }

    /**
     * Reads a vessel as it is stored now.
     *
     * @param code the TA's ship id, for example {@code "MV-3"}
     * @return the stored vessel
     */
    public Vessel vessel(String code) {
        Vessel vessel = new HibernateVesselRepository(db.sessionFactory()).findByCode(code);
        assertTrue(vessel != null, "no vessel " + code);
        return vessel;
    }

    /**
     * Reads a port as it is stored now.
     *
     * @param code the TA's port id, for example {@code "MCT-1"}
     * @return the stored port
     */
    public Port port(String code) {
        Port port = new HibernatePortRepository(db.sessionFactory()).findByCode(code);
        assertTrue(port != null, "no port " + code);
        return port;
    }

    /**
     * Reads an account.
     *
     * @param username the user name
     * @return the stored account
     */
    public User user(String username) {
        return new HibernateUserRepository(db.sessionFactory()).findByUsername(username);
    }

    /**
     * A restricted area across the narrowest part of the Strait of Hormuz, reaching the land on both sides, so it
     * blocks every way between the Gulf and the Gulf of Oman.
     *
     * @return the corners as [latitude, longitude]
     */
    public static List<GeoPoint> hormuz() {
        return List.of(new GeoPoint(26.2, 56.3), new GeoPoint(26.8, 56.3), new GeoPoint(26.8, 56.6),
                new GeoPoint(26.2, 56.6));
    }

    /**
     * Creates the Hormuz zone as Administrator {@code ada}, confirming the vessels inside (FR-66).
     *
     * @return the saved, active zone
     */
    public RestrictedArea createHormuzZone() {
        return open("ada").areas().createArea("Hormuz Red Zone", "Naval blockade",
                com.fleetops.domain.enums.RiskLevel.HIGH, hormuz(), true);
    }

    @Override
    public void close() {
        for (AppContext window : windows) {
            window.close();
        }
        windows.clear();
    }
}
