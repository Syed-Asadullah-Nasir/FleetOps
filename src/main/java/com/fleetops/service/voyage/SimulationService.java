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

/**
 * The simulated clock (FR-57). While it runs, every beat moves the vessels along their routes.
 *
 * <p>Each beat ({@link #tick()}) looks at every unfinished voyage. A vessel moves only if its voyage is In
 * Transit or Diverted, has a route, and the vessel itself is On Voyage with a speed above zero. A held
 * voyage never moves, whatever the vessel's status says (FR-70); neither does a planned voyage, a voyage
 * without a route, or a vessel that is retired, has an invalid position or is under assistance. A vessel
 * that reaches its destination port completes its voyage and becomes Idle (FR-59). The one voyage that
 * moves without a route to its destination is an exit-and-hold leg out of a restricted area (FR-68): its
 * vessel sails the exit leg and, at its end, the voyage is held instead of completed (FR-73).
 *
 * <p>Each step burns fuel as the fuel strategy says for the path sailed, by default distance times the
 * vessel's burn rate (FR-57). If the fuel runs out on the way, the vessel stops where it ran out, its voyage
 * is held and a critical alert is raised (FR-78). Otherwise, if the fuel left does not cover the rest of the
 * route plus the reserve, a low-fuel alert is raised through the alert service (FR-35, FR-38).
 *
 * <p>Each vessel is moved in its own transaction. If someone else changed the vessel or its voyage at the
 * same moment, that vessel is skipped for this beat and the others still move (FR-83). The events of a
 * vessel, such as {@link FleetEventType#VESSEL_MOVED}, are published through the {@link
 * FleetEventPublisher} only after that vessel's transaction has committed.
 *
 * <p>The clock starts paused (FR-87). The Dispatcher starts, stops and resumes it and sets its speed; it
 * runs on its own executor, never on the Swing thread. A separate heartbeat checks for unanswered help
 * requests (FR-82), also while the clock is stopped.
 *
 * <p>The clock acts for the Dispatcher who runs it (NFR-11): its actions are recorded for that Dispatcher, and
 * it does nothing while nobody, or somebody who is not a Dispatcher, is logged in.
 */
public class SimulationService {

    /** Real seconds between two beats of the clock. */
    public static final int TICK_SECONDS = 1;

    /** Default speed: one real second is ten simulated minutes. */
    public static final double DEFAULT_SPEED = 600.0;

    /** Slowest allowed speed: real time. */
    public static final double MIN_SPEED = 1.0;

    /** Fastest allowed speed: one real second is one simulated hour. */
    public static final double MAX_SPEED = 3600.0;

    /** Real seconds between two checks of the heartbeat for unanswered help requests (FR-82). */
    public static final int HEARTBEAT_SECONDS = 30;

    /** How long stopping waits for a running beat to finish before it interrupts it. */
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
    /** Run at every beat of the heartbeat while a Dispatcher is logged in (FR-82 presence); {@code null} for none. */
    private volatile Runnable dispatcherBeat;

    /**
     * Creates the clock, paused (FR-87).
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param voyageService completes arrived voyages, holds voyages whose vessel ran out of fuel or reached
     *        the safe point of an exit-and-hold leg
     * @param fuel estimates the fuel burned on each step
     * @param alerts raises the fuel alerts
     * @param work runs the step of one vessel in one transaction
     * @param events told about moved vessels
     * @param auth tells who is logged in
     * @param clock gives the current time, for the time stamps of the positions
     */
    public SimulationService(VoyageRepository voyages, VesselRepository vessels, VoyageService voyageService, FuelService fuel,
            AlertService alerts, UnitOfWork work, FleetEventPublisher events, AuthService auth, Clock clock) {
        this(voyages, vessels, voyageService, fuel, alerts, work, events, auth, clock, SimulationService::newExecutor);
    }

    /**
     * Creates the clock, paused (FR-87), with a given source of executors, so that tests control the beat.
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param voyageService completes arrived voyages, holds voyages whose vessel ran out of fuel or reached
     *        the safe point of an exit-and-hold leg
     * @param fuel estimates the fuel burned on each step
     * @param alerts raises the fuel alerts and checks the help-request reminders
     * @param work runs the step of one vessel in one transaction
     * @param events told about moved vessels
     * @param auth tells who is logged in
     * @param clock gives the current time
     * @param executors makes a new single-threaded executor for the clock and one for the heartbeat
     */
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

    /**
     * Returns the speed of the clock.
     *
     * @return how many simulated seconds pass in one real second
     */
    public double getSpeed() {
        return speed;
    }

    /**
     * Tells whether the clock is running. It is paused when the application starts (FR-87).
     *
     * @return {@code true} if the clock is running
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * Starts the clock: from now on a beat runs every {@value #TICK_SECONDS} second (FR-57). Nothing happens
     * if it is already running.
     *
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public synchronized void start() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        if (running) {
            return;
        }
        clockExecutor = executors.get();
        clockExecutor.scheduleAtFixedRate(this::safeTick, TICK_SECONDS, TICK_SECONDS, TimeUnit.SECONDS);
        running = true;
    }

    /**
     * Resumes the clock after it was stopped (FR-57); the same as {@link #start()}.
     *
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
    public void resume() {
        start();
    }

    /**
     * Pauses the clock (FR-57) and shuts its executor down cleanly: no new beat starts, a running beat may
     * finish for up to {@value #STOP_TIMEOUT_SECONDS} seconds and is interrupted after that. Nothing happens
     * if the clock is not running. The heartbeat for reminders is not affected.
     *
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     */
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
        // Waiting outside the lock, because a running beat holds it until it is done.
        shutDownCleanly(executor);
    }

    /**
     * Changes how fast simulated time passes (FR-57).
     *
     * @param factor simulated seconds per real second, from {@value #MIN_SPEED} to {@value #MAX_SPEED}
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the factor is not a number in that range
     */
    public void setSpeed(double factor) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        if (Double.isNaN(factor) || factor < MIN_SPEED || factor > MAX_SPEED) {
            throw new ValidationException("speed", "The clock speed must be from " + (int) MIN_SPEED + " to "
                    + (int) MAX_SPEED + " times real time.");
        }
        speed = factor;
    }

    /**
     * Starts the heartbeat that checks every {@value #HEARTBEAT_SECONDS} seconds for help requests that
     * stayed unanswered too long (FR-82). It runs whether the clock is running or not, so the application
     * starts it once at start-up. Nothing happens if it is already running.
     */
    public synchronized void startHeartbeat() {
        if (heartbeatExecutor != null) {
            return;
        }
        heartbeatExecutor = executors.get();
        heartbeatExecutor.scheduleAtFixedRate(this::checkReminders, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Stops the heartbeat, for example when the application closes.
     */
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

    /**
     * Sets what the heartbeat also does at each beat while a Dispatcher is logged in: the record that a
     * Dispatcher is present (FR-82, see {@code PresenceService}). A failure is logged and does not stop the
     * reminders.
     *
     * @param action the action, or {@code null} for none
     */
    public void setDispatcherBeat(Runnable action) {
        this.dispatcherBeat = action;
    }

    /**
     * One check of the heartbeat: raises reminders for help requests that stayed unanswered too long
     * (FR-82). Reminders are for the Dispatchers, so the check runs only while a Dispatcher is logged in:
     * with several windows open on one database, a Vessel Operator or Administrator window does not run it,
     * and the reminders are raised by the Dispatcher's window only. A problem is logged, so the heartbeat
     * keeps running.
     */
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

    /** A beat run by the executor: an exception would cancel all later beats, so it is logged instead. */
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

    /** One daemon thread, so a forgotten clock never keeps the application alive. */
    private static ScheduledExecutorService newExecutor() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "fleetops-clock");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Runs one beat: moves every vessel that is under way by its speed times the simulated time of one beat
     * ({@value #TICK_SECONDS} real second times the speed). Only a Dispatcher can start the clock (FR-57), so a
     * beat does something only while a Dispatcher is logged in; for nobody and for any other role it does
     * nothing (NFR-11), as {@link #checkReminders()} does. Problems with one vessel are logged and do not stop
     * the others.
     */
    public synchronized void tick() {
        User user = auth.currentUser();
        if (user == null || !user.hasRole(Role.DISPATCHER)) {
            return;
        }
        double stepHours = TICK_SECONDS * speed / 3600.0;
        for (Voyage candidate : voyages.findActive()) {
            int voyageId = candidate.getVoyageId();
            // FR-59 first: a vessel already at its destination arrives, before any route or zone check.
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

    /**
     * A cheap first look, without reading the settings: the vessel is within the largest allowed position
     * tolerance of its destination, so {@link VoyageService#arriveIfAtDestination} is worth asking.
     */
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

    /** One vessel's move, inside its own transaction; the voyage is read again in that transaction. */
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
            // FR-78: the fuel runs out on the way; the vessel gets as far as the fuel on board takes it.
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

    /** The fuel the vessel burns on the path sailed, from the fuel strategy (distance times burn rate by default). */
    private double burnFor(RouteProgress.Step move, Vessel vessel) {
        if (move.distanceNm() <= 0) {
            return 0;
        }
        return fuel.estimate(RouteResult.of(move.path(), 0), vessel);
    }

    /**
     * FR-35 and FR-38 while sailing: if the fuel left does not cover the rest of the route plus the reserve,
     * a low-fuel alert is raised (the alert service raises it once while it is open). The voyage's fuel check
     * is saved when its result flips, not on every beat.
     */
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

    /** FR-78: the critical alert when a vessel runs out of fuel. */
    private void raiseOutOfFuel(Voyage voyage, Vessel vessel) {
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.CRITICAL, ConflictDetectionService.OUT_OF_FUEL_PREFIX
                + vessel.getName() + " ran out of fuel at " + vessel.getPosition() + " on voyage #" + voyage.getVoyageId()
                + " to " + voyage.getDestination().getName() + ".", vessel);
        alert.setVoyage(voyage);
        alerts.raiseCritical(alert);
    }

    /** FR-70 and the other rules about who moves: see the class description. */
    private static boolean underWay(Voyage voyage) {
        boolean voyageMoving = voyage.getStatus() == VoyageStatus.IN_TRANSIT || voyage.getStatus() == VoyageStatus.DIVERTED;
        Vessel vessel = voyage.getVessel();
        return voyageMoving
                && (voyage.getRouteStatus() != RouteStatus.NO_ROUTE || endsAtSafePoint(voyage))
                && voyage.getRoute().size() >= 2
                && vessel.getStatus() == VesselStatus.ON_VOYAGE
                && vessel.getSpeedKnots() > 0;
    }

    /**
     * Tells whether the voyage only sails an exit leg to a safe point and then holds there (exit and hold,
     * FR-68, FR-73): its route status is No route and every waypoint belongs to the exit leg. Such a voyage
     * moves although it has no route to its destination, and reaching the end of the leg is not an arrival.
     */
    private static boolean endsAtSafePoint(Voyage voyage) {
        return voyage.getRouteStatus() == RouteStatus.NO_ROUTE && !voyage.getRoute().isEmpty()
                && voyage.getRoute().stream().allMatch(Waypoint::isExitLeg);
    }
}
