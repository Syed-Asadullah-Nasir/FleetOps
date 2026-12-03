package com.fleetops.service.admin;

import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.voyage.SimulationService;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Supplies the status bar: clock, active restricted areas and database state. */
public class StatusService {

    private static final Logger LOGGER = Logger.getLogger(StatusService.class.getName());

    /** The state shown in the status bar. */
    public record Status(boolean clockRunning, double clockSpeed, int activeAreas, boolean databaseReachable) {
    }

    private final AuthService auth;
    private final RestrictedAreaRepository areas;
    private final SimulationService simulation;
    private final BooleanSupplier databaseReachable;

    /** Creates the service. */
    public StatusService(AuthService auth, RestrictedAreaRepository areas, SimulationService simulation,
            BooleanSupplier databaseReachable) {
        this.auth = Objects.requireNonNull(auth, "auth");
        this.areas = Objects.requireNonNull(areas, "areas");
        this.simulation = Objects.requireNonNull(simulation, "simulation");
        this.databaseReachable = Objects.requireNonNull(databaseReachable, "databaseReachable");
    }

    /** Reads the state now. */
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
