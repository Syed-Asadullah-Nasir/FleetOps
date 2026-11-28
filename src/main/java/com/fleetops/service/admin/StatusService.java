package com.fleetops.service.admin;

import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.voyage.SimulationService;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * What the status bar at the bottom of the window shows (approved extension, as in the mockups): whether the
 * simulated clock runs and how fast, how many restricted areas are active, and whether the database can be
 * reached. It only reads; any logged-in user may see it.
 *
 * <p>The clock is the one of this program window ({@link SimulationService} lives in each program), so a
 * window that does not run the clock shows it as paused. The database state comes from the change poller, which
 * reads the database every second while somebody is logged in.
 */
public class StatusService {

    private static final Logger LOGGER = Logger.getLogger(StatusService.class.getName());

    /**
     * The state shown in the status bar.
     *
     * @param clockRunning whether the simulated clock of this window runs
     * @param clockSpeed simulated seconds per real second
     * @param activeAreas the number of active restricted areas, or {@code -1} if it could not be read
     * @param databaseReachable whether the database could be reached
     */
    public record Status(boolean clockRunning, double clockSpeed, int activeAreas, boolean databaseReachable) {
    }

    private final AuthService auth;
    private final RestrictedAreaRepository areas;
    private final SimulationService simulation;
    private final BooleanSupplier databaseReachable;

    /**
     * Creates the service.
     *
     * @param auth who is logged in
     * @param areas the restricted areas, to count the active ones
     * @param simulation the simulated clock
     * @param databaseReachable tells whether the database could be reached at the last attempt
     */
    public StatusService(AuthService auth, RestrictedAreaRepository areas, SimulationService simulation,
            BooleanSupplier databaseReachable) {
        this.auth = Objects.requireNonNull(auth, "auth");
        this.areas = Objects.requireNonNull(areas, "areas");
        this.simulation = Objects.requireNonNull(simulation, "simulation");
        this.databaseReachable = Objects.requireNonNull(databaseReachable, "databaseReachable");
    }

    /**
     * Reads the state now. A database problem is not an error here: the state then says the database is not
     * reachable and the number of active areas is unknown.
     *
     * @return the state
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public Status current() {
        AccessControl.requireLoggedIn(auth.currentUser());
        int active = -1;
        boolean reachable = databaseReachable.getAsBoolean();
        try {
            active = areas.findActive().size();
        } catch (RuntimeException e) {
            reachable = false;
            LOGGER.log(Level.FINE, "The active areas could not be counted for the status bar", e);
        }
        return new Status(simulation.isRunning(), simulation.getSpeed(), active, reachable);
    }
}
