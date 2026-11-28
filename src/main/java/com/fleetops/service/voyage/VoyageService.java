package com.fleetops.service.voyage;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ConfirmationRequiredException;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PortProximity;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.strategy.route.RouteResult;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Plans and changes voyages (FR-23 to FR-32, FR-74, FR-77).
 *
 * <p>All actions are for the Dispatcher and each method checks the role itself (NFR-11). Each action
 * saves the voyage with its route, a voyage event and, where needed, the vessel's status and an audit
 * entry in one transaction (NFR-07). Whenever the route changes the fuel check is repeated (FR-36). After
 * the transaction a {@link FleetEventType#VOYAGE_CHANGED} event is published with the voyage, so the map
 * and the alerts can follow (FR-26, FR-35).
 *
 * <p>"No route available" is not an error here: the voyage is saved with the route status
 * {@link RouteStatus#NO_ROUTE}, no route through a restricted area, and the reason in
 * {@link Voyage#getRouteMessage()}, so the planner can offer hold, divert or override (FR-26, FR-27).
 */
public class VoyageService implements FleetEventListener {

    /** Longest note of a voyage event; the same as the database column. */
    public static final int MAX_NOTE_LENGTH = 255;

    /**
     * The version to pass when the caller has no screen copy to compare with (the clock, tests, the batch
     * recalculation): no stale-copy check is made. Real versions start at 0.
     */
    private static final int ANY_VERSION = -1;

    private static final Logger LOGGER = Logger.getLogger(VoyageService.class.getName());

    /** Voyages whose route follows a change of a restricted area automatically (FR-30). */
    private static final Set<VoyageStatus> AUTO_RECALCULATED =
            EnumSet.of(VoyageStatus.PLANNED, VoyageStatus.IN_TRANSIT, VoyageStatus.DIVERTED);

    private final VoyageRepository voyages;
    private final VesselRepository vessels;
    private final PortRepository ports;
    private final RoutingService routing;
    private final FuelService fuel;
    private final AuditService audit;
    private final PositionCheck positions;
    private final UnitOfWork work;
    private final FleetEventPublisher events;
    private final AuthService auth;
    private final Clock clock;
    private final DiversionAdvisor advisor;

    /**
     * Creates the service.
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param ports where ports are stored
     * @param routing calculates routes
     * @param fuel checks the fuel
     * @param audit records overrides (NFR-13)
     * @param positions gives the position tolerance, used to tell whether two places are the same
     * @param work runs several saves in one transaction
     * @param events told when a voyage changed
     * @param auth tells who is logged in
     */
    public VoyageService(VoyageRepository voyages, VesselRepository vessels, PortRepository ports, RoutingService routing,
            FuelService fuel, AuditService audit, PositionCheck positions, UnitOfWork work, FleetEventPublisher events,
            AuthService auth) {
        this(voyages, vessels, ports, routing, fuel, audit, positions, work, events, auth, Clock.systemDefaultZone());
    }

    /**
     * Creates the service with a given clock, so that tests control the time of progress updates (FR-80).
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param ports where ports are stored
     * @param routing calculates routes
     * @param fuel checks the fuel
     * @param audit records overrides (NFR-13)
     * @param positions gives the position tolerance
     * @param work runs several saves in one transaction
     * @param events told when a voyage or vessel changed
     * @param auth tells who is logged in
     * @param clock gives the current time
     */
    public VoyageService(VoyageRepository voyages, VesselRepository vessels, PortRepository ports, RoutingService routing,
            FuelService fuel, AuditService audit, PositionCheck positions, UnitOfWork work, FleetEventPublisher events,
            AuthService auth, Clock clock) {
        this(voyages, vessels, ports, routing, fuel, audit, positions, work, events, auth, clock,
                new DiversionAdvisor(routing, ports, fuel));
    }

    /**
     * Creates the service with a given clock and diversion advisor.
     *
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param ports where ports are stored
     * @param routing calculates routes
     * @param fuel checks the fuel
     * @param audit records overrides (NFR-13)
     * @param positions gives the position tolerance
     * @param work runs several saves in one transaction
     * @param events told when a voyage or vessel changed
     * @param auth tells who is logged in
     * @param clock gives the current time
     * @param advisor works out the options for a voyage without a route (FR-27, FR-28)
     */
    public VoyageService(VoyageRepository voyages, VesselRepository vessels, PortRepository ports, RoutingService routing,
            FuelService fuel, AuditService audit, PositionCheck positions, UnitOfWork work, FleetEventPublisher events,
            AuthService auth, Clock clock, DiversionAdvisor advisor) {
        this.advisor = Objects.requireNonNull(advisor, "advisor");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.routing = Objects.requireNonNull(routing, "routing");
        this.fuel = Objects.requireNonNull(fuel, "fuel");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.work = Objects.requireNonNull(work, "work");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Lists every voyage, newest first, so that a voyage can be chosen for a voyage report (FR-61).
     *
     * @return all voyages ordered by id, highest first, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is neither Administrator
     *         nor Dispatcher
     */
    public List<Voyage> listVoyages() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.DISPATCHER);
        return voyages.findAll().stream()
                .sorted(Comparator.comparingInt(Voyage::getVoyageId).reversed())
                .toList();
    }

    /**
     * Lists the voyages the Dispatcher should be offered a recalculation for once a restricted area has been
     * deactivated or deleted (FR-73): every unfinished voyage that is Held or has the route status No route.
     * The list is read from the database, so it also covers areas an Administrator changed while no
     * Dispatcher was logged in. Nothing is changed; the Dispatcher recalculates with {@link #recalculate}.
     *
     * @return the voyages, oldest first, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     */
    public List<Voyage> voyagesToRecheck() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return voyages.findActive().stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .filter(v -> v.getStatus() == VoyageStatus.HELD || v.getRouteStatus() == RouteStatus.NO_ROUTE)
                .sorted(Comparator.comparingInt(Voyage::getVoyageId))
                .toList();
    }

    /**
     * Plans a voyage and calculates its route (FR-23 to FR-25). If no route exists the voyage is still
     * saved, with the route status No route and the reason in {@link Voyage#getRouteMessage()} (FR-26).
     *
     * @param vesselId the vessel
     * @param originPortId the origin port, or {@code 0} to start from the vessel's current position
     * @param destinationId the destination port
     * @param departureTime when the voyage starts
     * @return the saved voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the vessel or a port does not exist or is not usable, the vessel is
     *         retired, has an invalid position, no fuel or another active voyage, the departure time is
     *         missing, origin and destination are the same place (FR-24, FR-71, FR-74, FR-77), or the origin is
     *         a port the vessel is not at (approved extension "Origin rule", narrows FR-23)
     */
    public Voyage planVoyage(int vesselId, int originPortId, int destinationId, LocalDateTime departureTime) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Vessel vessel = loadVessel(vesselId);
            requireAssignable(vessel, 0);
            Port origin = originPortId == 0 ? null : loadPort(originPortId, "originPortId");
            requireOriginAtVessel(vessel, origin);
            Port destination = loadPort(destinationId, "destinationId");
            requireDifferentPlaces(vessel, origin, destination);
            Voyage voyage = new Voyage(vessel, origin, destination, dispatcher, requireDeparture(departureTime));
            if (origin == null) {
                voyage.setOriginPoint(vessel.getPosition());
            }
            tryRoute(voyage, () -> origin == null ? routing.calculate(vessel, destination) : routing.calculate(origin, destination));
            addEvent(voyage, dispatcher, VoyageEventType.CREATED, voyage.getRouteMessage());
            return keepMessage(voyage, voyages.save(voyage));
        });
        return published(saved);
    }

    /**
     * Changes the origin, destination and departure time of a planned voyage and calculates its route
     * again (FR-32).
     *
     * @param voyageId the voyage
     * @param originPortId the origin port, or {@code 0} to start from the vessel's current position
     * @param destinationId the destination port
     * @param departureTime when the voyage starts
     * @return the saved voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException as for {@link #planVoyage}, or if the voyage is not Planned any more
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public Voyage editVoyage(int voyageId, int originPortId, int destinationId, LocalDateTime departureTime) {
        return editVoyage(voyageId, ANY_VERSION, originPortId, destinationId, departureTime);
    }

    /**
     * Same as {@link #editVoyage(int, int, int, LocalDateTime)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @param originPortId as in the method without a version
     * @param destinationId as in the method without a version
     * @param departureTime as in the method without a version
     * @return the saved voyage
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public Voyage editVoyage(int voyageId, int expectedVersion, int originPortId, int destinationId, LocalDateTime departureTime) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            if (voyage.getStatus() != VoyageStatus.PLANNED || started(voyage)) {
                throw new ValidationException("status", "Only a planned voyage that has not started can be edited.");
            }
            Vessel vessel = voyage.getVessel();
            requireAssignable(vessel, voyageId);
            Port origin = originPortId == 0 ? null : loadPort(originPortId, "originPortId");
            requireOriginAtVessel(vessel, origin);
            Port destination = loadPort(destinationId, "destinationId");
            requireDifferentPlaces(vessel, origin, destination);
            voyage.setOrigin(origin);
            voyage.setOriginPoint(origin == null ? vessel.getPosition() : null);
            voyage.setDestination(destination);
            voyage.setDepartureTime(requireDeparture(departureTime));
            voyage.setOverrideReason(null);
            tryRoute(voyage, () -> origin == null ? routing.calculate(vessel, destination) : routing.calculate(origin, destination));
            addEvent(voyage, dispatcher, VoyageEventType.RECALCULATED, "Voyage edited. " + voyage.getRouteMessage());
            return keepMessage(voyage, voyages.save(voyage));
        });
        return published(saved);
    }

    /**
     * Starts a planned or diverted voyage that has a route: the voyage becomes In Transit and the vessel
     * On Voyage (FR-31).
     *
     * @param voyageId the voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist, has already started, is held or finished,
     *         or has no route
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public void start(int voyageId) {
        start(voyageId, ANY_VERSION);
    }

    /**
     * Same as {@link #start(int)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public void start(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            boolean startable = voyage.getStatus() == VoyageStatus.PLANNED || voyage.getStatus() == VoyageStatus.DIVERTED;
            if (!startable || started(voyage)) {
                throw new ValidationException("status", "Only a planned voyage that has not started yet can be started.");
            }
            if (voyage.getRouteStatus() == RouteStatus.NO_ROUTE) {
                throw new ValidationException("routeStatus",
                        "This voyage has no route. Please hold it, divert it to a reachable port or override first.");
            }
            voyage.setStatus(VoyageStatus.IN_TRANSIT);
            Vessel vessel = voyage.getVessel();
            vessel.setStatus(VesselStatus.ON_VOYAGE);
            vessels.save(vessel);
            addEvent(voyage, dispatcher, VoyageEventType.STARTED, null);
            return voyages.save(voyage);
        });
        published(saved);
    }

    /**
     * Cancels a voyage that is not finished yet (FR-32, FR-76). The vessel becomes Idle again unless it is
     * under assistance or has an invalid position.
     *
     * @param voyageId the voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is already completed or cancelled
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public void cancel(int voyageId) {
        cancel(voyageId, ANY_VERSION);
    }

    /**
     * Same as {@link #cancel(int)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public void cancel(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            voyage.setStatus(VoyageStatus.CANCELLED);
            Vessel vessel = voyage.getVessel();
            if (vessel.getStatus() == VesselStatus.ON_VOYAGE || vessel.getStatus() == VesselStatus.HELD) {
                vessel.setStatus(VesselStatus.IDLE);
                vessels.save(vessel);
            }
            addEvent(voyage, dispatcher, VoyageEventType.CANCELLED, null);
            return voyages.save(voyage);
        });
        published(saved);
    }

    /**
     * Holds a voyage: the vessel keeps its position (FR-27). The voyage becomes Held and the vessel Held,
     * unless the vessel is under assistance.
     *
     * @param voyageId the voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist, is already held, or is finished
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public void hold(int voyageId) {
        hold(voyageId, ANY_VERSION);
    }

    /**
     * Same as {@link #hold(int)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public void hold(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            if (voyage.getStatus() == VoyageStatus.HELD) {
                throw new ValidationException("status", "This voyage is already held.");
            }
            voyage.hold();
            Vessel vessel = voyage.getVessel();
            if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
                vessel.setStatus(VesselStatus.HELD);
                vessels.save(vessel);
            }
            addEvent(voyage, dispatcher, VoyageEventType.HELD, null);
            return voyages.save(voyage);
        });
        published(saved);
    }

    /**
     * Overrides "No route available" (FR-27, FR-29): the voyage gets a route inside the navigable water
     * that ignores the restricted areas and is marked Overridden. The reason, the Dispatcher and the time
     * are kept in the voyage history and in the audit log (NFR-13). A held voyage continues.
     *
     * @param voyageId the voyage
     * @param reason why the Dispatcher overrides, required
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is finished, or the reason is missing or
     *         too long
     * @throws NoRouteAvailableException if even the navigable water alone has no connection
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public void overrideRoute(int voyageId, String reason) {
        overrideRoute(voyageId, ANY_VERSION, reason);
    }

    /**
     * Same as {@link #overrideRoute(int, String)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @param reason as in the method without a version
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public void overrideRoute(int voyageId, int expectedVersion, String reason) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String text = requireReason(reason);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            applyRoute(voyage, routing.calculateMinExposure(currentStart(voyage), voyage.getDestination()));
            markOverridden(voyage, dispatcher, text);
            resumeIfHeld(voyage);
            return keepMessage(voyage, voyages.save(voyage));
        });
        published(saved);
    }

    /**
     * Lists the ports a voyage can be diverted to (FR-28): every active port other than the destination
     * (and, before the start, the origin) that can be reached without crossing an active restricted area,
     * nearest by route first. Each option carries its fuel check; a port the fuel on board plus the reserve
     * cannot reach may only be chosen through an override (FR-79).
     *
     * @param voyageId the voyage
     * @return the reachable ports ordered by route distance, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is finished
     */
    public List<DivertOption> divertOptions(int voyageId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage voyage = loadVoyage(voyageId);
        requireUnfinished(voyage);
        List<DivertOption> options = new ArrayList<>();
        for (Port port : ports.findAll()) {
            if (!port.isActive() || port.getPortId() == voyage.getDestination().getPortId() || isPlannedOrigin(voyage, port)) {
                continue;
            }
            try {
                RouteResult route = routeFromCurrent(voyage, port);
                options.add(new DivertOption(port, route, fuel.check(route, voyage.getVessel())));
            } catch (NoRouteAvailableException unreachable) {
                // not listed: it cannot be reached without crossing an active restricted area (FR-28)
            }
        }
        options.sort(Comparator.comparingDouble(option -> option.route().getDistanceNm()));
        return options;
    }

    /**
     * Works out the options for a voyage without a route, in categories and with a fuel check on each (FR-27,
     * FR-28, FR-68, FR-69, FR-79): see {@link DiversionAdvisor}. Nothing is saved or published; the
     * Dispatcher confirms an option with {@link #divert}, {@link #hold} or {@link #exitAndHold}, so the audit
     * and the events stay those of these actions (FR-27 to FR-30).
     *
     * @param voyageId the voyage
     * @return the situation, the ranked options with the recommended one first, the fuel range and a message
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     * @throws ValidationException if the voyage does not exist or is finished, or no navigable water has been
     *         imported yet
     */
    public DiversionRecommendation recommendDiversion(int voyageId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage voyage = loadVoyage(voyageId);
        requireUnfinished(voyage);
        return advisor.advise(voyage);
    }

    /**
     * Diverts a voyage to another port (FR-27, FR-28): the voyage gets the route to that port and the
     * status Diverted. A port that the fuel on board plus the reserve cannot reach needs an override
     * reason (FR-79); the voyage is then also marked Overridden and the override is audited (NFR-13). A
     * held voyage continues.
     *
     * <p>If the route starts inside an active restricted area, it is the route with the least distance
     * inside the areas (see {@link RoutingService#calculateLeastExposure}), beginning with the exit leg
     * (FR-68), and the current destination may be chosen too, because it can be the best option. A route
     * that enters an area after its exit leg, for example to a port inside an area, needs an override reason
     * in the same way (FR-29, FR-69).
     *
     * @param voyageId the voyage
     * @param portId the new destination
     * @param overrideReason why the Dispatcher chooses a port the fuel cannot reach or whose route enters an
     *        active area; {@code null} or blank otherwise, and ignored when neither applies
     * @return the saved voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage or port does not exist or cannot be used, the port is the
     *         current destination of a voyage outside every area, or an override is needed and no reason
     *         was given
     * @throws NoRouteAvailableException if the port cannot be reached without crossing an active area, or,
     *         from inside an area, not even through the navigable water
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public Voyage divert(int voyageId, int portId, String overrideReason) {
        return divert(voyageId, ANY_VERSION, portId, overrideReason);
    }

    /**
     * Same as {@link #divert(int, int, String)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @param portId as in the method without a version
     * @param overrideReason as in the method without a version
     * @return the saved voyage
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public Voyage divert(int voyageId, int expectedVersion, int portId, String overrideReason) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String reason = overrideReason == null || overrideReason.isBlank() ? null : requireReason(overrideReason);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            Port port = loadPort(portId, "portId");
            GeoPoint start = currentStart(voyage);
            if (PortProximity.isAt(start, port.getLocation(), positions.toleranceNm())) {
                throw new ValidationException("portId", voyage.getVessel().getName() + " is already at " + port.getName() + ".");
            }
            boolean inside = routing.isInsideActiveZone(start);
            if (!inside && port.getPortId() == voyage.getDestination().getPortId()) {
                throw new ValidationException("portId", "The voyage already goes to " + port.getName() + ".");
            }
            RouteResult route = inside ? routing.calculateLeastExposure(start, port) : routeFromCurrent(voyage, port);
            boolean entersZone = inside && routing.entersActiveZone(route);
            if (entersZone && reason == null) {
                throw new ValidationException("portId", String.format(Locale.ROOT,
                        "The route to %s runs %.1f NM inside active restricted areas after the exit leg. "
                                + "This port can only be chosen through an override with a written reason.",
                        port.getName(), routing.insideZonesNm(route)));
            }
            FuelCheck check = fuel.check(route, voyage.getVessel());
            if (!check.isSufficient() && reason == null) {
                throw new ValidationException("portId", String.format(Locale.ROOT,
                        "The fuel on board plus the reserve is not enough to reach %s (%.1f t short). "
                                + "This port can only be chosen through an override with a written reason.",
                        port.getName(), check.shortfallT()));
            }
            boolean wasHeld = voyage.getStatus() == VoyageStatus.HELD;
            voyage.setDestination(port);
            applyRoute(voyage, route);
            voyage.divert(new ArrayList<>(voyage.getRoute()));
            voyage.setOverrideReason(null);
            addEvent(voyage, dispatcher, VoyageEventType.DIVERTED, "Diverted to " + port.getName());
            if (!check.isSufficient() || entersZone) {
                markOverridden(voyage, dispatcher, reason);
            }
            Vessel vessel = voyage.getVessel();
            if (wasHeld && vessel.getStatus() == VesselStatus.HELD) {
                vessel.setStatus(started(voyage) ? VesselStatus.ON_VOYAGE : VesselStatus.IDLE);
                vessels.save(vessel);
            }
            return keepMessage(voyage, voyages.save(voyage));
        });
        return published(saved);
    }

    /**
     * "Recalculate all" on the Voyages tab (approved extension): recalculates every unfinished voyage the Dispatcher
     * may want a fresh route for, one by one with {@link #recalculate(int)}, the method of the FR-73 banner, each in
     * its own transaction, so one failure does not stop the others. Never automatic; the Dispatcher starts it.
     *
     * <p>Included: Planned, In Transit and Diverted voyages, and Held voyages without a route (held because they
     * were blocked; a route resumes them, as in FR-73). Left as they are: overridden voyages (they keep the route
     * the Dispatcher accepted, FR-29, as in the automatic recalculation of FR-30) and Held voyages that have a
     * route (held on purpose, FR-27, or out of fuel, FR-78; a recalculation would resume them).
     *
     * @param progress told after each voyage how many are done and how many there are; may be {@code null}
     * @return what happened
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     */
    public RecalculationSummary recalculateUnfinished(java.util.function.BiConsumer<Integer, Integer> progress) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        List<Voyage> unfinished = voyages.findActive().stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .sorted(Comparator.comparingInt(Voyage::getVoyageId))
                .toList();
        int routed = 0;
        List<String> noRoute = new java.util.ArrayList<>();
        List<String> skipped = new java.util.ArrayList<>();
        List<String> failed = new java.util.ArrayList<>();
        for (int i = 0; i < unfinished.size(); i++) {
            Voyage candidate = unfinished.get(i);
            String skip = skipReason(candidate);
            if (skip != null) {
                skipped.add(describe(candidate) + ": " + skip);
            } else {
                try {
                    Voyage result = recalculate(candidate.getVoyageId());
                    if (result.getRouteStatus() == RouteStatus.NO_ROUTE) {
                        noRoute.add(describe(result));
                    } else {
                        routed++;
                    }
                } catch (com.fleetops.exception.FleetOpsException e) {
                    failed.add(describe(candidate) + ": " + e.getMessage());
                }
            }
            if (progress != null) {
                progress.accept(i + 1, unfinished.size());
            }
        }
        return new RecalculationSummary(routed, noRoute, skipped, failed);
    }

    /** Why "Recalculate all" leaves an unfinished voyage as it is, or {@code null} to recalculate it. */
    private static String skipReason(Voyage voyage) {
        if (voyage.getRouteStatus() == RouteStatus.OVERRIDDEN) {
            return "overridden, keeps the route that was accepted";
        }
        if (voyage.getStatus() == VoyageStatus.HELD && voyage.getRouteStatus() != RouteStatus.NO_ROUTE) {
            return "held with a route, not resumed";
        }
        return null;
    }

    /** For example "V-5 MV-7 Gharial to Muscat". */
    private static String describe(Voyage voyage) {
        Vessel vessel = voyage.getVessel();
        return "V-" + voyage.getVoyageId() + " " + vessel.getCode() + " " + vessel.getName() + " to "
                + voyage.getDestination().getName();
    }

    /**
     * Calculates the route of a voyage again on demand (FR-30), from the vessel's position once the voyage
     * has started. The fuel check is repeated (FR-36). If a route is found, an override is no longer needed
     * and a held voyage continues; if not, the voyage gets the route status No route (FR-26).
     *
     * @param voyageId the voyage
     * @return the saved voyage; its route message says what was found
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is finished
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public Voyage recalculate(int voyageId) {
        return recalculate(voyageId, ANY_VERSION);
    }

    /**
     * Same as {@link #recalculate(int)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @return the saved voyage
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public Voyage recalculate(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            return recalculate(voyage, dispatcher, "Recalculated on request. ");
        });
        return published(saved);
    }

    /**
     * Gives a vessel inside an active restricted area an exit route (FR-68): an exit leg to the nearest
     * safe point, marked for the map, then the route to the destination. If there is no exit path, the
     * voyage gets the route status No route, so hold, divert or override can follow (FR-26, FR-27).
     *
     * @param voyageId the voyage
     * @return the saved voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is finished, or the vessel is not inside
     *         an active restricted area
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public Voyage requestExitRoute(int voyageId) {
        return requestExitRoute(voyageId, ANY_VERSION);
    }

    /**
     * Same as {@link #requestExitRoute(int)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @return the saved voyage
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public Voyage requestExitRoute(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            RouteResult route;
            try {
                route = routing.calculateExit(voyage.getVessel(), voyage.getDestination());
            } catch (NoRouteAvailableException e) {
                clearRoute(voyage, e.getMessage());
                addEvent(voyage, dispatcher, VoyageEventType.EXIT_ROUTE, voyage.getRouteMessage());
                return keepMessage(voyage, voyages.save(voyage));
            }
            if (!route.getWaypoints().get(0).isExitLeg()) {
                throw new ValidationException("vesselId", "The vessel " + voyage.getVessel().getName()
                        + " is not inside an active restricted area. Please recalculate the route instead.");
            }
            applyRoute(voyage, route);
            voyage.setRouteStatus(RouteStatus.ROUTED);
            voyage.setOverrideReason(null);
            resumeIfHeld(voyage);
            addEvent(voyage, dispatcher, VoyageEventType.EXIT_ROUTE, voyage.getRouteMessage());
            return keepMessage(voyage, voyages.save(voyage));
        });
        return published(saved);
    }

    /**
     * Lets a vessel inside an active restricted area sail the exit leg to the nearest safe point and hold
     * there (FR-27, FR-68, FR-73): the "exit and hold" option of {@link #recommendDiversion(int)}. The route
     * becomes the exit leg alone and the route status stays No route, because the destination still cannot
     * be reached; the clock holds the voyage when the vessel reaches the safe point. A held voyage continues
     * for the exit leg. A voyage that has not started yet and was planned from the vessel's current position
     * is started for the exit leg only: it becomes In transit and the vessel On voyage, so the clock moves it to
     * the safe point and holds it there. If the fuel on board plus the reserve does not cover the exit leg, a
     * written reason is needed (FR-79), which is kept in the history with the Dispatcher and the time.
     *
     * @param voyageId the voyage
     * @param overrideReason why the Dispatcher accepts an exit leg the fuel cannot cover; {@code null} or
     *        blank otherwise, and ignored when the fuel is sufficient
     * @return the saved voyage
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the voyage does not exist or is finished, has not started and was planned
     *         from a port, the vessel is not inside an active restricted area, or the fuel is not sufficient and
     *         no reason was given
     * @throws NoRouteAvailableException if there is no safe water to exit to
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the voyage meanwhile
     */
    public Voyage exitAndHold(int voyageId, String overrideReason) {
        return exitAndHold(voyageId, ANY_VERSION, overrideReason);
    }

    /**
     * Same as {@link #exitAndHold(int, String)}, but only if the voyage is still the one the user saw: if
     * it changed since {@code expectedVersion} was read, the action is rejected (FR-83).
     *
     * @param voyageId the voyage
     * @param expectedVersion the version of the voyage the user saw ({@link Voyage#getVersion()})
     * @param overrideReason as in the method without a version
     * @return the saved voyage
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed by someone else since
     *         {@code expectedVersion}; the user is asked to reload it
     */
    public Voyage exitAndHold(int voyageId, int expectedVersion, String overrideReason) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        String reason = overrideReason == null || overrideReason.isBlank() ? null : requireReason(overrideReason);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            Vessel vessel = voyage.getVessel();
            boolean wasStarted = started(voyage);
            if (!wasStarted && voyage.getOrigin() != null) {
                throw new ValidationException("status", "This voyage has not started and departs from "
                        + voyage.getOrigin().getName() + ", not from the vessel's position. Please hold or divert it instead.");
            }
            RouteResult leg = routing.calculateExit(vessel, null);
            if (leg.getPoints().size() < 2) {
                throw new ValidationException("vesselId", "The vessel " + vessel.getName()
                        + " is not inside an active restricted area. Please hold it instead.");
            }
            FuelCheck check = fuel.check(leg, vessel);
            if (!check.isSufficient() && reason == null) {
                throw new ValidationException("reason", String.format(Locale.ROOT,
                        "The fuel on board plus the reserve does not cover the exit leg (%.1f t short). "
                                + "It can only be chosen through an override with a written reason.", check.shortfallT()));
            }
            applyRoute(voyage, leg);
            voyage.setRouteStatus(RouteStatus.NO_ROUTE);
            voyage.setOverrideReason(check.isSufficient() ? null : reason);
            voyage.setRouteMessage(String.format(Locale.ROOT,
                    "Exit leg of %.1f NM to the nearest safe point; the vessel holds there until a restricted area changes.",
                    leg.getDistanceNm()));
            if (wasStarted) {
                resumeIfHeld(voyage);
            } else {
                startForTheExitLeg(voyage, dispatcher);
            }
            addEvent(voyage, dispatcher, VoyageEventType.EXIT_ROUTE, "Exit and hold at the nearest safe point");
            if (!check.isSufficient()) {
                addEvent(voyage, dispatcher, VoyageEventType.OVERRIDDEN, reason);
            }
            audit.record(dispatcher, AuditEntityType.VOYAGE, voyage.getVoyageId(), "EXIT_AND_HOLD");
            return keepMessage(voyage, voyages.save(voyage));
        });
        return published(saved);
    }

    /**
     * Holds a voyage whose vessel has reached the safe point at the end of an exit-and-hold leg (FR-73). The
     * voyage and the vessel become Held; the voyage keeps the route status No route until the Dispatcher
     * recalculates, diverts or overrides. Nothing changes if the voyage is already held.
     *
     * <p>Only the Dispatcher's clock calls this (NFR-11); the Dispatcher is recorded on the voyage event. Inside
     * the clock's transaction for the vessel, the change is published only after that transaction commits.
     *
     * @param voyageId the voyage
     * @return the saved voyage
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     * @throws ValidationException if the voyage does not exist or is finished
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed at the same time
     */
    public Voyage holdAtSafePoint(int voyageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId);
            requireUnfinished(voyage);
            if (voyage.getStatus() == VoyageStatus.HELD) {
                return voyage;
            }
            voyage.hold();
            Vessel vessel = voyage.getVessel();
            if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
                vessel.setStatus(VesselStatus.HELD);
            }
            vessels.save(vessel);
            addEvent(voyage, user, VoyageEventType.HELD, "Reached the safe point after the exit leg");
            Voyage saved = voyages.save(voyage);
            work.afterCommit(() -> published(saved));
            return saved;
        });
    }

    /**
     * Recalculates the routes of planned, in-transit and diverted voyages when a restricted area changes
     * (FR-30). Held voyages are left for the Dispatcher to recalculate (FR-73) and overridden voyages keep
     * the route the Dispatcher accepted. The change is recorded for the user who changed the area. A
     * voyage that cannot be saved is logged and skipped, so the others are still updated.
     *
     * @param fleetEvent the event; only {@link FleetEventType#ZONE_CHANGED} and {@link FleetEventType#PORT_CHANGED}
     *        are handled, and never an external one (see {@link FleetEvent#isExternal()}): the window that changed
     *        the area or port has already recalculated, and doing it again would repeat the history entries
     */
    @Override
    public void onEvent(FleetEvent fleetEvent) {
        User user = auth.currentUser();
        if (user == null || fleetEvent.isExternal()) {
            return;
        }
        if (fleetEvent.getType() == FleetEventType.PORT_CHANGED && fleetEvent.getPayload() instanceof Port port) {
            recalculateVoyagesOf(port, user);
            return;
        }
        if (fleetEvent.getType() != FleetEventType.ZONE_CHANGED) {
            return;
        }
        for (Voyage candidate : voyages.findActive()) {
            if (!AUTO_RECALCULATED.contains(candidate.getStatus()) || candidate.getRouteStatus() == RouteStatus.OVERRIDDEN) {
                continue;
            }
            try {
                published(work.inTransaction(() ->
                        recalculate(loadVoyage(candidate.getVoyageId()), user, "Recalculated after a restricted area changed. ")));
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Voyage " + candidate.getVoyageId() + " could not be recalculated", e);
            }
        }
    }

    /**
     * A port was moved (approved extension "Edit ports"): the Planned, In Transit and Diverted voyages that end at it,
     * or that start at it and have not left yet, get a route to or from the new position, as after a zone change
     * (FR-30). Held and overridden voyages are left for the Dispatcher, as there. A voyage that cannot be saved is
     * logged and skipped.
     */
    private void recalculateVoyagesOf(Port port, User user) {
        for (Voyage candidate : voyages.findActive()) {
            boolean ends = candidate.getDestination().getPortId() == port.getPortId();
            boolean starts = candidate.getOrigin() != null && candidate.getOrigin().getPortId() == port.getPortId()
                    && !started(candidate);
            if (!(ends || starts) || !AUTO_RECALCULATED.contains(candidate.getStatus())
                    || candidate.getRouteStatus() == RouteStatus.OVERRIDDEN) {
                continue;
            }
            try {
                published(work.inTransaction(() -> recalculate(loadVoyage(candidate.getVoyageId()), user,
                        "Recalculated after the port " + port.getName() + " was moved. ")));
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Voyage " + candidate.getVoyageId() + " could not be recalculated", e);
            }
        }
    }

    /**
     * Records a progress update from the Vessel Operator: position, speed, fuel on board and, optionally,
     * the voyage status (FR-58). The update is for the vessel the operator's account is linked to.
     *
     * <p>It is rejected if the vessel has no active voyage (FR-80) or the position lies outside the
     * navigable water (FR-71). If the new position is farther from the previous one than the vessel could
     * have travelled at its speed since the previous position was recorded, a {@link
     * ConfirmationRequiredException} asks the operator to confirm, and nothing is saved until the update is
     * sent again with {@code confirmed} set (FR-80). Without a previous time there is nothing to compare with.
     *
     * <p>The status may be Held, which holds the voyage, or In Transit, which continues a held voyage that
     * had started and has a route. Vessel and voyage are saved in one transaction (NFR-07); afterwards
     * {@link FleetEventType#VESSEL_MOVED} and, if the status changed, {@link FleetEventType#VOYAGE_CHANGED}
     * are published (NFR-02).
     *
     * @param position the vessel's position
     * @param speedKnots the speed in knots, from 0 to {@value VesselService#MAX_SPEED_KNOTS}
     * @param fuelT the fuel on board in tons, from 0 to the tank capacity
     * @param status {@link VoyageStatus#IN_TRANSIT}, {@link VoyageStatus#HELD} or {@code null} to keep it
     * @param confirmed {@code true} if the operator confirmed a position the vessel could hardly have reached
     * @return the saved vessel
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if a value is missing or out of range, the account has no usable vessel
     *         (FR-85), the vessel has no active voyage, or the status cannot be set
     * @throws ConfirmationRequiredException if the jump needs the operator's confirmation
     * @throws com.fleetops.exception.ConcurrentUpdateException if the vessel was changed at the same time,
     *         for example by the simulated clock (FR-83)
     */
    public Vessel updateProgress(GeoPoint position, double speedKnots, double fuelT, VoyageStatus status, boolean confirmed) {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        if (position == null) {
            throw new ValidationException("position", "Please choose the position on the map.");
        }
        requireRange(speedKnots, "speedKnots", "The speed", VesselService.MAX_SPEED_KNOTS);
        requireRange(fuelT, "fuelCurrentT", "The fuel on board", VesselService.MAX_FUEL_T);
        if (status != null && status != VoyageStatus.IN_TRANSIT && status != VoyageStatus.HELD) {
            throw new ValidationException("status", "The voyage status can be set to In Transit or Held.");
        }
        return work.inTransaction(() -> {
            Vessel vessel = operatorsVessel(operator);
            if (vessel.getFuelCapacityT() != null && fuelT > vessel.getFuelCapacityT()) {
                throw new ValidationException("fuelCurrentT", String.format(Locale.ROOT,
                        "The fuel on board cannot be more than the tank capacity of %.2f t.", vessel.getFuelCapacityT()));
            }
            Voyage voyage = voyages.findByVessel(vessel.getVesselId()).stream()
                    .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                    .findFirst()
                    .orElseThrow(() -> new ValidationException("voyage",
                            "Your vessel has no active voyage, so there is no progress to update."));
            requireInWater(position);
            LocalDateTime now = LocalDateTime.now(clock);
            if (!confirmed && vessel.getPositionUpdatedAt() != null) {
                double hours = Math.max(0, Duration.between(vessel.getPositionUpdatedAt(), now).toMillis() / 3_600_000.0);
                double limit = vessel.getSpeedKnots() * hours;
                double distance = vessel.getPosition().distanceNmTo(position);
                if (distance > limit + 1e-6) {
                    throw new ConfirmationRequiredException(distance, limit);
                }
            }
            vessel.moveTo(position, now);
            vessel.setSpeedKnots(speedKnots);
            vessel.setFuelCurrentT(fuelT);
            boolean voyageChanged = applyOperatorStatus(voyage, vessel, status, operator);
            Vessel savedVessel = vessels.save(vessel);
            if (voyageChanged) {
                Voyage savedVoyage = voyages.save(voyage);
                work.afterCommit(() -> published(savedVoyage));
            }
            work.afterCommit(() -> events.publish(new FleetEvent(FleetEventType.VESSEL_MOVED, savedVessel)));
            return savedVessel;
        });
    }

    /**
     * Returns the active voyage of the Vessel Operator's own vessel (FR-51, FR-60), so the operator can see the
     * destination, the voyage status and the estimated arrival. A vessel has at most one active voyage (FR-24);
     * a Completed or Cancelled voyage is not active.
     *
     * @return the voyage, or empty if the vessel has none
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Vessel Operator
     * @throws ValidationException if the account is not linked to a vessel or the vessel is retired (FR-85)
     */
    public Optional<Voyage> myActiveVoyage() {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        Vessel vessel = operatorsVessel(operator);
        return voyages.findByVessel(vessel.getVesselId()).stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .findFirst();
    }

    /**
     * Completes a voyage whose vessel has reached its destination port, for the simulated clock (FR-59).
     * The voyage becomes Completed and the vessel Idle (unless it is under assistance).
     *
     * <p>Only the Dispatcher's clock calls this (NFR-11): the clock runs while a Dispatcher is logged in and
     * does nothing for any other role. The Dispatcher is recorded on the voyage event. Inside the clock's
     * transaction for the vessel, the voyage change is published only after that transaction commits.
     *
     * @param voyageId the voyage
     * @return the saved voyage
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     * @throws ValidationException if the voyage does not exist or is not under way (In Transit or Diverted)
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed at the same time
     */
    public Voyage completeArrival(int voyageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId);
            if (voyage.getStatus() != VoyageStatus.IN_TRANSIT && voyage.getStatus() != VoyageStatus.DIVERTED) {
                throw new ValidationException("status", "Only a voyage under way can arrive.");
            }
            return arrive(voyage, user);
        });
    }

    /**
     * Completes a started voyage whose vessel is already within the position tolerance (FR-14) of its
     * destination port, for the simulated clock (FR-59). The clock asks this before it looks at the route or
     * the zones, so a vessel that is at its destination arrives even when the port lies inside an active
     * restricted area and no route can be calculated (for example a voyage diverted to the port it was
     * already at). The voyage must have started and be In transit, Diverted or Held; it becomes Completed and
     * the vessel Idle (unless it is under assistance).
     *
     * <p>Only the Dispatcher's clock calls this (NFR-11). Inside the clock's transaction, the change is
     * published only after that transaction commits.
     *
     * @param voyageId the voyage
     * @return {@code true} if the voyage arrived now
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     * @throws ValidationException if the voyage does not exist
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed at the same time
     */
    public boolean arriveIfAtDestination(int voyageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId);
            VoyageStatus status = voyage.getStatus();
            boolean underWay = status == VoyageStatus.IN_TRANSIT || status == VoyageStatus.DIVERTED
                    || status == VoyageStatus.HELD;
            if (!underWay || !started(voyage) || !isAtDestination(voyage)) {
                return false;
            }
            arrive(voyage, user);
            return true;
        });
    }

    /**
     * Tells whether the vessel of a voyage is within the position tolerance (FR-14) of the voyage's destination
     * port.
     *
     * @param voyage the voyage
     * @return {@code true} if it is at its destination
     */
    public boolean isAtDestination(Voyage voyage) {
        return voyage.getDestination() != null
                && PortProximity.isAt(voyage.getVessel().getPosition(), voyage.getDestination().getLocation(),
                        positions.toleranceNm());
    }

    /** Completes a voyage: Completed, vessel Idle unless under assistance, event, published after commit. */
    private Voyage arrive(Voyage voyage, User user) {
        voyage.complete();
        Vessel vessel = voyage.getVessel();
        if (vessel.getStatus() == VesselStatus.ON_VOYAGE || vessel.getStatus() == VesselStatus.HELD) {
            vessel.setStatus(VesselStatus.IDLE);
        }
        vessels.save(vessel);
        addEvent(voyage, user, VoyageEventType.COMPLETED, "Arrived at " + voyage.getDestination().getName());
        Voyage saved = voyages.save(voyage);
        work.afterCommit(() -> published(saved));
        return saved;
    }

    /**
     * Holds a voyage because its vessel ran out of fuel, for the simulated clock (FR-78). The voyage becomes
     * Held with its fuel check marked insufficient, and the vessel Held (unless it is under assistance).
     * Nothing changes if the voyage is already held.
     *
     * <p>Only the Dispatcher's clock calls this (NFR-11): the clock runs while a Dispatcher is logged in and
     * does nothing for any other role. The Dispatcher is recorded on the voyage event. Inside the clock's
     * transaction for the vessel, the voyage change is published only after that transaction commits.
     *
     * @param voyageId the voyage
     * @return the saved voyage
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher (NFR-11)
     * @throws ValidationException if the voyage does not exist or is finished
     * @throws com.fleetops.exception.ConcurrentUpdateException if the voyage was changed at the same time
     */
    public Voyage holdOutOfFuel(int voyageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId);
            requireUnfinished(voyage);
            if (voyage.getStatus() == VoyageStatus.HELD) {
                return voyage;
            }
            voyage.hold();
            voyage.setFuelSufficient(false);
            Vessel vessel = voyage.getVessel();
            if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
                vessel.setStatus(VesselStatus.HELD);
            }
            vessels.save(vessel);
            addEvent(voyage, user, VoyageEventType.HELD, "Out of fuel");
            Voyage saved = voyages.save(voyage);
            work.afterCommit(() -> published(saved));
            return saved;
        });
    }

    // --- shared steps --------------------------------------------------------------------------------

    /** The vessel the operator's account is linked to (FR-85). */
    private Vessel operatorsVessel(User operator) {
        Vessel vessel = vessels.findByOperator(operator.getUserId());
        if (vessel == null) {
            throw new ValidationException("vessel", "Your account is not linked to a vessel. Please ask an Administrator.");
        }
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            throw new ValidationException("vessel", "Your vessel " + vessel.getName() + " is retired. Please ask an Administrator.");
        }
        return vessel;
    }

    private static void requireRange(double value, String field, String label, double max) {
        if (Double.isNaN(value) || value < 0 || value > max) {
            throw new ValidationException(field, label + " must be from 0 to " + max + ".");
        }
    }

    /** FR-71: a position entered by an operator must lie in the navigable water (within the tolerance). */
    private void requireInWater(GeoPoint position) {
        NavigableArea area = ports.getNavigableArea();
        if (area == null) {
            return;
        }
        double tolerance = positions.toleranceNm();
        double outside = positions.distanceOutsideNm(area, position);
        if (outside > tolerance) {
            throw new ValidationException("position", String.format(Locale.ROOT,
                    "The position %s is %.2f NM outside the navigable water (allowed: %.2f NM).", position, outside, tolerance));
        }
    }

    /**
     * Applies the status an operator chose: Held holds the voyage; In Transit continues a held voyage that
     * had started and has a route.
     *
     * @return {@code true} if the voyage changed
     */
    private boolean applyOperatorStatus(Voyage voyage, Vessel vessel, VoyageStatus status, User operator) {
        if (status == VoyageStatus.HELD && voyage.getStatus() != VoyageStatus.HELD) {
            voyage.hold();
            if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
                vessel.setStatus(VesselStatus.HELD);
            }
            addEvent(voyage, operator, VoyageEventType.HELD, "Held by the vessel operator");
            return true;
        }
        if (status != VoyageStatus.IN_TRANSIT) {
            return false;
        }
        if (!started(voyage)) {
            throw new ValidationException("status", "The Dispatcher has not started this voyage yet.");
        }
        if (voyage.getStatus() != VoyageStatus.HELD) {
            return false;
        }
        if (voyage.getRouteStatus() == RouteStatus.NO_ROUTE) {
            throw new ValidationException("status",
                    "This voyage has no route. The Dispatcher must recalculate, divert or override it first.");
        }
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        if (vessel.getStatus() == VesselStatus.HELD) {
            vessel.setStatus(VesselStatus.ON_VOYAGE);
        }
        addEvent(voyage, operator, VoyageEventType.STARTED, "Continued by the vessel operator");
        return true;
    }

    private Voyage recalculate(Voyage voyage, User user, String notePrefix) {
        if (tryRoute(voyage, () -> routeFromCurrent(voyage, voyage.getDestination()))) {
            resumeIfHeld(voyage);
        }
        addEvent(voyage, user, VoyageEventType.RECALCULATED, notePrefix + voyage.getRouteMessage());
        return keepMessage(voyage, voyages.save(voyage));
    }

    /** The route from where the voyage is now: the vessel once started (or planned from it), else the origin port. */
    private RouteResult routeFromCurrent(Voyage voyage, Port destination) {
        if (started(voyage) || voyage.getOrigin() == null) {
            return routing.calculate(voyage.getVessel(), destination);
        }
        return routing.calculate(voyage.getOrigin(), destination);
    }

    private static boolean isPlannedOrigin(Voyage voyage, Port port) {
        return !started(voyage) && voyage.getOrigin() != null && voyage.getOrigin().getPortId() == port.getPortId();
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("reason", "Please write a reason for the override.");
        }
        String text = reason.trim();
        if (text.length() > MAX_NOTE_LENGTH) {
            throw new ValidationException("reason", "The reason can have at most " + MAX_NOTE_LENGTH + " characters.");
        }
        return text;
    }

    /** Marks the voyage as overridden and records it in the history and the audit log (FR-29, NFR-13). */
    private void markOverridden(Voyage voyage, User dispatcher, String reason) {
        RouteStatus before = voyage.getRouteStatus();
        voyage.override(reason);
        voyage.setRouteMessage("Overridden: " + reason);
        addEvent(voyage, dispatcher, VoyageEventType.OVERRIDDEN, reason);
        audit.record(dispatcher, AuditEntityType.VOYAGE, voyage.getVoyageId(), "OVERRIDE", before.name(), RouteStatus.OVERRIDDEN.name());
    }

    /**
     * Starts a voyage that had not started yet for its exit leg only (exit and hold before the start): the voyage
     * becomes In transit and the vessel On voyage, unless it is under assistance.
     */
    private void startForTheExitLeg(Voyage voyage, User dispatcher) {
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        Vessel vessel = voyage.getVessel();
        if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
            vessel.setStatus(VesselStatus.ON_VOYAGE);
            vessels.save(vessel);
        }
        addEvent(voyage, dispatcher, VoyageEventType.STARTED, "Started for the exit leg only");
    }

    /**
     * A held voyage that gets a route again continues: In Transit if it had started, otherwise Planned.
     * The vessel follows, unless it is under assistance.
     */
    private void resumeIfHeld(Voyage voyage) {
        if (voyage.getStatus() != VoyageStatus.HELD) {
            return;
        }
        boolean underway = started(voyage);
        voyage.setStatus(underway ? VoyageStatus.IN_TRANSIT : VoyageStatus.PLANNED);
        Vessel vessel = voyage.getVessel();
        if (vessel.getStatus() == VesselStatus.HELD) {
            vessel.setStatus(underway ? VesselStatus.ON_VOYAGE : VesselStatus.IDLE);
            vessels.save(vessel);
        }
    }

    /** The point the route starts from now: the vessel once the voyage has started, otherwise the origin. */
    private static GeoPoint currentStart(Voyage voyage) {
        if (started(voyage) || voyage.getOrigin() == null) {
            return voyage.getVessel().getPosition();
        }
        return voyage.getOrigin().getLocation();
    }

    private Voyage loadVoyage(int voyageId, int expectedVersion) {
        Voyage voyage = loadVoyage(voyageId);
        if (expectedVersion != ANY_VERSION && voyage.getVersion() != expectedVersion) {
            throw new ConcurrentUpdateException("voyage");
        }
        return voyage;
    }

    private Voyage loadVoyage(int voyageId) {
        return voyages.findById(voyageId)
                .orElseThrow(() -> new ValidationException("voyageId", "The voyage no longer exists. Please reload the list."));
    }

    private Vessel loadVessel(int vesselId) {
        return vessels.findById(vesselId)
                .orElseThrow(() -> new ValidationException("vesselId", "The vessel no longer exists. Please reload the list."));
    }

    private Port loadPort(int portId, String field) {
        Port port = ports.findById(portId)
                .orElseThrow(() -> new ValidationException(field, "The port no longer exists. Please reload the list."));
        if (!port.isActive()) {
            throw new ValidationException(field, "The port " + port.getName() + " is not in use. Please choose another port.");
        }
        return port;
    }

    private static void requireUnfinished(Voyage voyage) {
        if (voyage.getStatus() == VoyageStatus.COMPLETED || voyage.getStatus() == VoyageStatus.CANCELLED) {
            throw new ValidationException("status", "This voyage is already " + voyage.getStatus().name().toLowerCase()
                    + " and cannot be changed.");
        }
    }

    /** FR-24, FR-71, FR-77: a vessel can take a voyage only if it is usable and has no other active one. */
    private void requireAssignable(Vessel vessel, int ownVoyageId) {
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            throw new ValidationException("vesselId", "The vessel " + vessel.getName() + " is retired and cannot be assigned.");
        }
        if (vessel.getStatus() == VesselStatus.POSITION_INVALID) {
            throw new ValidationException("vesselId", "The position of " + vessel.getName()
                    + " lies outside the navigable water. An Administrator must correct it first.");
        }
        boolean busy = voyages.findByVessel(vessel.getVesselId()).stream()
                .anyMatch(v -> v.getVoyageId() != ownVoyageId && v.getStatus() != VoyageStatus.COMPLETED
                        && v.getStatus() != VoyageStatus.CANCELLED);
        if (busy) {
            throw new ValidationException("vesselId", "The vessel " + vessel.getName()
                    + " already has an active voyage. It must be completed or cancelled first.");
        }
        fuel.requireFuelOnBoard(vessel);
    }

    /**
     * The port a vessel is at (its position within the position tolerance of the port, FR-14): the only port a
     * voyage of this vessel may start from, besides its current position (approved extension "Origin rule",
     * narrows FR-23). Nothing is stored.
     *
     * @param vesselId the vessel
     * @return the port, or empty when the vessel is at sea
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not a Dispatcher
     * @throws ValidationException if the vessel does not exist
     */
    public Optional<Port> originPortOf(int vesselId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return portAt(loadVessel(vesselId));
    }

    private Optional<Port> portAt(Vessel vessel) {
        return PortProximity.portAt(vessel.getPosition(), ports.findAll(), Port::getLocation, positions.toleranceNm());
    }

    /**
     * Origin rule (approved extension, narrows FR-23): a voyage starts where the vessel is, from its current
     * position or from the port it is at. Only new and edited voyages are checked; existing voyages keep their
     * origin.
     */
    private void requireOriginAtVessel(Vessel vessel, Port origin) {
        if (origin == null || PortProximity.isAt(vessel.getPosition(), origin.getLocation(), positions.toleranceNm())) {
            return;
        }
        String who = vessel.getCode() + " " + vessel.getName();
        Optional<Port> at = portAt(vessel);
        throw new ValidationException("originPortId", at.isPresent()
                ? who + " is at " + at.get().getName() + "; a voyage can only start from its current position or from "
                        + at.get().getName() + "."
                : who + " is at sea; a voyage can only start from its current position.");
    }

    /** FR-74: origin and destination must not be the same place. */
    private void requireDifferentPlaces(Vessel vessel, Port origin, Port destination) {
        boolean same = origin != null ? origin.getPortId() == destination.getPortId()
                : vessel.getPosition().distanceNmTo(destination.getLocation()) <= positions.toleranceNm();
        if (same) {
            throw new ValidationException("destinationId",
                    "The origin and the destination are the same place. Please choose another destination.");
        }
    }

    private static LocalDateTime requireDeparture(LocalDateTime departureTime) {
        if (departureTime == null) {
            throw new ValidationException("departureTime", "Please choose a departure time.");
        }
        return departureTime;
    }

    /** Tells whether the voyage has been started, so its route begins at the vessel's position. */
    private static boolean started(Voyage voyage) {
        return voyage.getHistory().stream().anyMatch(e -> e.getEventType() == VoyageEventType.STARTED);
    }

    /**
     * Calculates and applies a route. If there is none, the route is cleared and the voyage gets the route
     * status No route (FR-26); the reason is kept in the route message.
     *
     * @return {@code true} if a route was found
     */
    private boolean tryRoute(Voyage voyage, Supplier<RouteResult> calculation) {
        try {
            applyRoute(voyage, calculation.get());
            voyage.setRouteStatus(RouteStatus.ROUTED);
            voyage.setOverrideReason(null);
            return true;
        } catch (NoRouteAvailableException e) {
            clearRoute(voyage, e.getMessage());
            return false;
        }
    }

    /** Puts a route on the voyage with its distance, arrival time and fuel check (FR-25, FR-34, FR-36). */
    private void applyRoute(Voyage voyage, RouteResult route) {
        voyage.setRoute(new ArrayList<>(route.getWaypoints()));
        voyage.setDistanceNm(route.getDistanceNm());
        LocalDateTime from = started(voyage) ? LocalDateTime.now() : voyage.getDepartureTime();
        double speed = voyage.getVessel().getSpeedKnots();
        voyage.setEta(speed > 0 ? from.plusSeconds(Math.round(route.getDistanceNm() / speed * 3600)) : null);
        FuelCheck check = fuel.check(route, voyage.getVessel());
        voyage.setEstFuelT(check.estimateT());
        voyage.setFuelSufficient(check.isSufficient());
        voyage.setFuelShortfallT(check.shortfallT());
        voyage.setRouteMessage(check.isSufficient() ? route.getMessage()
                : route.getMessage() + String.format(Locale.ROOT,
                        " Not enough fuel: %.1f t short of the %.1f t needed with the reserve.", check.shortfallT(), check.requiredT()));
    }

    /** Removes the route, so nothing is drawn through a restricted area (FR-26). */
    private static void clearRoute(Voyage voyage, String message) {
        voyage.setRoute(new ArrayList<>());
        voyage.setRouteStatus(RouteStatus.NO_ROUTE);
        voyage.setDistanceNm(null);
        voyage.setEta(null);
        voyage.setEstFuelT(null);
        voyage.setFuelSufficient(null);
        voyage.setFuelShortfallT(null);
        voyage.setRouteMessage(message);
    }

    private static void addEvent(Voyage voyage, User user, VoyageEventType type, String note) {
        String text = note == null || note.length() <= MAX_NOTE_LENGTH ? note : note.substring(0, MAX_NOTE_LENGTH);
        voyage.getHistory().add(new VoyageEvent(voyage, user, type, text));
    }

    /** The route message is not stored, so it is copied to the object returned by the save. */
    private static Voyage keepMessage(Voyage source, Voyage saved) {
        saved.setRouteMessage(source.getRouteMessage());
        return saved;
    }

    private Voyage published(Voyage voyage) {
        events.publish(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage));
        return voyage;
    }
}
