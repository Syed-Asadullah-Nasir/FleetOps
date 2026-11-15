package com.fleetops.service.voyage;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.strategy.route.RouteResult;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The simulated clock (FR-57). While it runs, every beat moves the vessels along their routes.
 *
 * <p>Each beat ({@link #tick()}) looks at every unfinished voyage. A vessel moves only if its voyage is In
 * Transit or Diverted, has a route, and the vessel itself is On Voyage with a speed above zero. A held
 * voyage never moves, whatever the vessel's status says (FR-70); neither does a planned voyage, a voyage
 * without a route, or a vessel that is retired, has an invalid position or is under assistance. A vessel
 * that reaches its destination port completes its voyage and becomes Idle (FR-59).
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
 * <p>The clock acts as the system: its actions are recorded for the logged-in user. While nobody is
 * logged in the clock does nothing.
 */
public class SimulationService {

    /** Real seconds between two beats of the clock. */
    public static final int TICK_SECONDS = 1;

    /** Default speed: one real second is ten simulated minutes. */
    public static final double DEFAULT_SPEED = 600.0;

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
    private volatile double speed = DEFAULT_SPEED;

    /**
     * Creates the clock, paused (FR-87).
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param voyageService completes arrived voyages and holds voyages whose vessel ran out of fuel
     * @param fuel estimates the fuel burned on each step
     * @param alerts raises the fuel alerts
     * @param work runs the step of one vessel in one transaction
     * @param events told about moved vessels
     * @param auth tells who is logged in
     * @param clock gives the current time, for the time stamps of the positions
     */
    public SimulationService(VoyageRepository voyages, VesselRepository vessels, VoyageService voyageService, FuelService fuel,
            AlertService alerts, UnitOfWork work, FleetEventPublisher events, AuthService auth, Clock clock) {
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
     * Runs one beat: moves every vessel that is under way by its speed times the simulated time of one beat
     * ({@value #TICK_SECONDS} real second times the speed). Does nothing while nobody is logged in.
     * Problems with one vessel are logged and do not stop the others.
     */
    public synchronized void tick() {
        if (auth.currentUser() == null) {
            return;
        }
        double stepHours = TICK_SECONDS * speed / 3600.0;
        for (Voyage candidate : voyages.findActive()) {
            if (!underWay(candidate)) {
                continue;
            }
            int voyageId = candidate.getVoyageId();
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
        if (move.arrived()) {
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
                && voyage.getRouteStatus() != RouteStatus.NO_ROUTE
                && voyage.getRoute().size() >= 2
                && vessel.getStatus() == VesselStatus.ON_VOYAGE
                && vessel.getSpeedKnots() > 0;
    }
}
