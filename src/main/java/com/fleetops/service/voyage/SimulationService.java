package com.fleetops.service.voyage;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.auth.AuthService;
import com.fleetops.strategy.route.RouteResult;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** The simulated clock (FR-57). */
public class SimulationService {

    public static final int TICK_SECONDS = 1;
    public static final double DEFAULT_SPEED = 600.0;
    public static final double MIN_SPEED = 1.0;
    public static final double MAX_SPEED = 3600.0;
    public static final int HEARTBEAT_SECONDS = 30;
    private static final long STOP_TIMEOUT_SECONDS = 5;

    private static final Logger LOGGER = Logger.getLogger(SimulationService.class.getName());

    private final VoyageRepository voyages;
    private final VesselRepository vessels;
    private final VoyageService voyageService;
    private final FuelService fuel;
    private final AlertService alerts;
    private final UnitOfWork work;
    private final FleetEventPublisher events;
    private final AuthService auth;
    private final Clock clock;
    private final Supplier<ScheduledExecutorService> executors;
    private volatile double speed = DEFAULT_SPEED;
    private volatile boolean running;
    private ScheduledExecutorService clockExecutor;
    private ScheduledExecutorService heartbeatExecutor;
    private volatile Runnable dispatcherBeat;

    /** Creates the clock, paused (FR-87). */
    public SimulationService(VoyageRepository voyages, VesselRepository vessels, VoyageService voyageService, FuelService fuel,
            AlertService alerts, UnitOfWork work, FleetEventPublisher events, AuthService auth, Clock clock) {
        this(voyages, vessels, voyageService, fuel, alerts, work, events, auth, clock, SimulationService::newExecutor);
    }

    /** Creates the clock, paused (FR-87), with a given source of executors, so that tests control the beat. */
    public SimulationService(VoyageRepository voyages, VesselRepository vessels, VoyageService voyageService, FuelService fuel,
            AlertService alerts, UnitOfWork work, FleetEventPublisher events, AuthService auth, Clock clock,
            Supplier<ScheduledExecutorService> executors) {
        this.executors = Objects.requireNonNull(executors, "executors");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.voyageService = Objects.requireNonNull(voyageService, "voyageService");
        this.fuel = Objects.requireNonNull(fuel, "fuel");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.work = Objects.requireNonNull(work, "work");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Returns the speed of the clock. */
    public double getSpeed() {
        return speed;
    }

    /** Tells whether the clock is running. */
    public boolean isRunning() {
        return running;
    }

    /** Starts the simulated clock. */
    public synchronized void start() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        if (running) {
            return;
        }
        clockExecutor = executors.get();
        clockExecutor.scheduleAtFixedRate(this::safeTick, TICK_SECONDS, TICK_SECONDS, TimeUnit.SECONDS);
        running = true;
    }

    /** Resumes the clock after it was stopped (FR-57); the same as start(). */
    public void resume() {
        start();
    }

    /** Pauses the clock and shuts its executor down cleanly (FR-57). */
    public void stop() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        ScheduledExecutorService executor;
        synchronized (this) {
            if (!running) {
                return;
            }
            running = false;
            executor = clockExecutor;
            clockExecutor = null;
        }
        // Wait outside the lock; a running beat holds it until done.
        shutDownCleanly(executor);
    }

    /** Changes how fast simulated time passes (FR-57). */
    public void setSpeed(double factor) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        if (Double.isNaN(factor) || factor < MIN_SPEED || factor > MAX_SPEED) {
            throw new ValidationException("speed", "The clock speed must be from " + (int) MIN_SPEED + " to "
                    + (int) MAX_SPEED + " times real time.");
        }
        speed = factor;
    }

    /** Starts the heartbeat that checks for unanswered help requests (FR-82). */
    public synchronized void startHeartbeat() {
        if (heartbeatExecutor != null) {
            return;
        }
        heartbeatExecutor = executors.get();
        heartbeatExecutor.scheduleAtFixedRate(this::checkReminders, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    /** Stops the heartbeat, for example when the application closes. */
    public void shutdownHeartbeat() {
        ScheduledExecutorService executor;
        synchronized (this) {
            executor = heartbeatExecutor;
            heartbeatExecutor = null;
        }
        if (executor != null) {
            shutDownCleanly(executor);
        }
    }

    /** Sets what the heartbeat also does while a Dispatcher is logged in (FR-82). */
    public void setDispatcherBeat(Runnable action) {
        this.dispatcherBeat = action;
    }

    /** One check of the heartbeat: raises reminders for help requests that stayed unanswered too long (FR-82). */
    public void checkReminders() {
        User user = auth.currentUser();
        if (user == null || !user.hasRole(Role.DISPATCHER)) {
            return;
        }
        Runnable beat = dispatcherBeat;
        if (beat != null) {
            try {
                beat.run();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "The Dispatcher heartbeat action failed", e);
            }
        }
        try {
            alerts.remindUnansweredHelpRequests(LocalDateTime.now(clock));
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "The check for unanswered help requests failed", e);
        }
    }

    private void safeTick() {
        try {
            tick();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "A beat of the clock failed", e);
        }
    }

    private static void shutDownCleanly(ScheduledExecutorService executor) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static ScheduledExecutorService newExecutor() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "fleetops-clock");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Runs one beat and moves every vessel that is under way. */
    public synchronized void tick() {
        User user = auth.currentUser();
        if (user == null || !user.hasRole(Role.DISPATCHER)) {
            return;
        }
        double stepHours = TICK_SECONDS * speed / 3600.0;
        for (Voyage candidate : voyages.findActive()) {
            int voyageId = candidate.getVoyageId();
            // FR-59: arrival is checked before any route or zone check.
            if (nearDestination(candidate) && voyageService.isAtDestination(candidate) && arrived(voyageId)) {
                continue;
            }
            if (!underWay(candidate)) {
                continue;
            }
            try {
                work.inTransaction(() -> {
                    step(voyageId, stepHours);
                    return null;
                });
            } catch (ConcurrentUpdateException changedMeanwhile) {
                LOGGER.log(Level.INFO, "Voyage " + voyageId + " was changed at the same time; its vessel waits for the next beat");
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Voyage " + voyageId + " could not be moved", e);
            }
        }
    }

    private static boolean nearDestination(Voyage voyage) {
        return voyage.getDestination() != null && voyage.getDestination().getLocation() != null
                && voyage.getVessel().getPosition() != null
                && voyage.getVessel().getPosition().distanceNmTo(voyage.getDestination().getLocation())
                        <= PositionCheck.MAX_TOLERANCE_NM;
    }

    private boolean arrived(int voyageId) {
        try {
            return voyageService.arriveIfAtDestination(voyageId);
        } catch (ConcurrentUpdateException changedMeanwhile) {
            LOGGER.log(Level.INFO, "Voyage " + voyageId + " was changed at the same time; its arrival waits for the next beat");
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Voyage " + voyageId + " could not arrive", e);
        }
        return false;
    }

    private void step(int voyageId, double stepHours) {
        Voyage voyage = voyages.findById(voyageId).orElse(null);
        if (voyage == null || !underWay(voyage)) {
            return;
        }
        Vessel vessel = voyage.getVessel();
        List<GeoPoint> route = voyage.getRoute().stream().map(Waypoint::getPoint).toList();
        GeoPoint from = vessel.getPosition();
        RouteProgress.Step move = RouteProgress.advance(route, from, vessel.getHeading(), vessel.getSpeedKnots() * stepHours);
        double burn = burnFor(move, vessel);
        boolean outOfFuel = false;
        if (burn > vessel.getFuelCurrentT()) {
            // FR-78: the vessel gets only as far as its fuel allows.
            double affordable = move.distanceNm() * vessel.getFuelCurrentT() / burn;
            move = RouteProgress.advance(route, from, vessel.getHeading(), affordable);
            burn = vessel.getFuelCurrentT();
            outOfFuel = !move.arrived();
        }
        vessel.consumeFuel(burn);
        vessel.moveTo(move.position(), LocalDateTime.now(clock));
        vessel.setHeading(move.heading());
        Vessel saved = vessels.save(vessel);
        work.afterCommit(() -> events.publish(new FleetEvent(FleetEventType.VESSEL_MOVED, saved)));
        if (move.arrived() && endsAtSafePoint(voyage)) {
            voyageService.holdAtSafePoint(voyageId);
        } else if (move.arrived()) {
            voyageService.completeArrival(voyageId);
        } else if (outOfFuel) {
            voyageService.holdOutOfFuel(voyageId);
            raiseOutOfFuel(voyage, vessel);
        } else {
            checkFuelForTheRest(voyage, vessel, move.remaining());
        }
    }

    private double burnFor(RouteProgress.Step move, Vessel vessel) {
        if (move.distanceNm() <= 0) {
            return 0;
        }
        return fuel.estimate(RouteResult.of(move.path(), 0), vessel);
    }

    private void checkFuelForTheRest(Voyage voyage, Vessel vessel, List<GeoPoint> remaining) {
        FuelCheck check = fuel.check(RouteResult.of(remaining, 0), vessel);
        boolean flipped = !Boolean.valueOf(check.isSufficient()).equals(voyage.getFuelSufficient());
        if (flipped) {
            voyage.setFuelSufficient(check.isSufficient());
            voyage.setFuelShortfallT(check.shortfallT());
            voyages.save(voyage);
        }
        if (!check.isSufficient()) {
            Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, String.format(Locale.ROOT,
                    "Not enough fuel for the rest of voyage #%d to %s: %.1f t short.", voyage.getVoyageId(),
                    voyage.getDestination().getName(), check.shortfallT()), vessel);
            alert.setVoyage(voyage);
            alerts.raise(alert);
        }
    }

    private void raiseOutOfFuel(Voyage voyage, Vessel vessel) {
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.CRITICAL, ConflictDetectionService.OUT_OF_FUEL_PREFIX
                + vessel.getName() + " ran out of fuel at " + vessel.getPosition() + " on voyage #" + voyage.getVoyageId()
                + " to " + voyage.getDestination().getName() + ".", vessel);
        alert.setVoyage(voyage);
        alerts.raiseCritical(alert);
    }

    private static boolean underWay(Voyage voyage) {
        boolean voyageMoving = voyage.getStatus() == VoyageStatus.IN_TRANSIT || voyage.getStatus() == VoyageStatus.DIVERTED;
        Vessel vessel = voyage.getVessel();
        return voyageMoving
                && (voyage.getRouteStatus() != RouteStatus.NO_ROUTE || endsAtSafePoint(voyage))
                && voyage.getRoute().size() >= 2
                && vessel.getStatus() == VesselStatus.ON_VOYAGE
                && vessel.getSpeedKnots() > 0;
    }

    private static boolean endsAtSafePoint(Voyage voyage) {
        return voyage.getRouteStatus() == RouteStatus.NO_ROUTE && !voyage.getRoute().isEmpty()
                && voyage.getRoute().stream().allMatch(Waypoint::isExitLeg);
    }
}
