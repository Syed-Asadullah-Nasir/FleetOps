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

/** Plans and changes voyages (FR-23 to FR-32, FR-74, FR-77). */
public class VoyageService implements FleetEventListener {

    public static final int MAX_NOTE_LENGTH = 255;
    private static final int ANY_VERSION = -1;

    private static final Logger LOGGER = Logger.getLogger(VoyageService.class.getName());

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

    /** Creates the service. */
    public VoyageService(VoyageRepository voyages, VesselRepository vessels, PortRepository ports, RoutingService routing,
            FuelService fuel, AuditService audit, PositionCheck positions, UnitOfWork work, FleetEventPublisher events,
            AuthService auth) {
        this(voyages, vessels, ports, routing, fuel, audit, positions, work, events, auth, Clock.systemDefaultZone());
    }

    /** Creates the service with a given clock, so that tests control the time of progress updates (FR-80). */
    public VoyageService(VoyageRepository voyages, VesselRepository vessels, PortRepository ports, RoutingService routing,
            FuelService fuel, AuditService audit, PositionCheck positions, UnitOfWork work, FleetEventPublisher events,
            AuthService auth, Clock clock) {
        this(voyages, vessels, ports, routing, fuel, audit, positions, work, events, auth, clock,
                new DiversionAdvisor(routing, ports, fuel));
    }

    /** Creates the service with a given clock and diversion advisor. */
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

    /** Lists every voyage, newest first, so that a voyage can be chosen for a voyage report (FR-61). */
    public List<Voyage> listVoyages() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR, Role.DISPATCHER);
        return voyages.findAll().stream()
                .sorted(Comparator.comparingInt(Voyage::getVoyageId).reversed())
                .toList();
    }

    /** Lists held and route-less voyages to offer a recalculation for (FR-73). */
    public List<Voyage> voyagesToRecheck() {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return voyages.findActive().stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .filter(v -> v.getStatus() == VoyageStatus.HELD || v.getRouteStatus() == RouteStatus.NO_ROUTE)
                .sorted(Comparator.comparingInt(Voyage::getVoyageId))
                .toList();
    }

    /** Plans a voyage and calculates its route (FR-23 to FR-25). */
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

    /** Changes a planned voyage and recalculates its route (FR-32). */
    public Voyage editVoyage(int voyageId, int originPortId, int destinationId, LocalDateTime departureTime) {
        return editVoyage(voyageId, ANY_VERSION, originPortId, destinationId, departureTime);
    }

    /** Like editVoyage(), but rejected if the voyage has changed (FR-83). */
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

    /** Starts a planned or diverted voyage that has a route (FR-31). */
    public void start(int voyageId) {
        start(voyageId, ANY_VERSION);
    }

    /** Like start(), but rejected if the voyage has changed (FR-83). */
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

    /** Cancels a voyage that is not finished yet (FR-32, FR-76). */
    public void cancel(int voyageId) {
        cancel(voyageId, ANY_VERSION);
    }

    /** Like cancel(), but rejected if the voyage has changed (FR-83). */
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

    /** Holds a voyage: the vessel keeps its position (FR-27). */
    public void hold(int voyageId) {
        hold(voyageId, ANY_VERSION);
    }

    /** Like hold(), but rejected if the voyage has changed (FR-83). */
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

    /** Overrides "No route available" with a route that ignores the zones (FR-27, FR-29). */
    public void overrideRoute(int voyageId, String reason) {
        overrideRoute(voyageId, ANY_VERSION, reason);
    }

    /** Like overrideRoute(), but rejected if the voyage has changed (FR-83). */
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

    /** Lists the ports a voyage can be diverted to, nearest first (FR-28). */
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
                // Not listed: unreachable without crossing an active restricted area (FR-28).
            }
        }
        options.sort(Comparator.comparingDouble(option -> option.route().getDistanceNm()));
        return options;
    }

    /** Works out the options for a voyage without a route (FR-27, FR-28). */
    public DiversionRecommendation recommendDiversion(int voyageId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage voyage = loadVoyage(voyageId);
        requireUnfinished(voyage);
        return advisor.advise(voyage);
    }

    /** Diverts a voyage to another port (FR-27, FR-28). */
    public Voyage divert(int voyageId, int portId, String overrideReason) {
        return divert(voyageId, ANY_VERSION, portId, overrideReason);
    }

    /** Like divert(), but rejected if the voyage has changed (FR-83). */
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

    /** Recalculates every eligible unfinished voyage, each in its own transaction. */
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

    private static String skipReason(Voyage voyage) {
        if (voyage.getRouteStatus() == RouteStatus.OVERRIDDEN) {
            return "overridden, keeps the route that was accepted";
        }
        if (voyage.getStatus() == VoyageStatus.HELD && voyage.getRouteStatus() != RouteStatus.NO_ROUTE) {
            return "held with a route, not resumed";
        }
        return null;
    }

    private static String describe(Voyage voyage) {
        Vessel vessel = voyage.getVessel();
        return "V-" + voyage.getVoyageId() + " " + vessel.getCode() + " " + vessel.getName() + " to "
                + voyage.getDestination().getName();
    }

    /** Recalculates the route of a voyage on demand (FR-30). */
    public Voyage recalculate(int voyageId) {
        return recalculate(voyageId, ANY_VERSION);
    }

    /** Like recalculate(), but rejected if the voyage has changed (FR-83). */
    public Voyage recalculate(int voyageId, int expectedVersion) {
        User dispatcher = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        Voyage saved = work.inTransaction(() -> {
            Voyage voyage = loadVoyage(voyageId, expectedVersion);
            requireUnfinished(voyage);
            return recalculate(voyage, dispatcher, "Recalculated on request. ");
        });
        return published(saved);
    }

    /** Gives a vessel inside a restricted area an exit route (FR-68). */
    public Voyage requestExitRoute(int voyageId) {
        return requestExitRoute(voyageId, ANY_VERSION);
    }

    /** Like requestExitRoute(), but rejected if the voyage has changed (FR-83). */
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

    /** Sails the exit leg to the nearest safe point and holds there (FR-27, FR-68). */
    public Voyage exitAndHold(int voyageId, String overrideReason) {
        return exitAndHold(voyageId, ANY_VERSION, overrideReason);
    }

    /** Like exitAndHold(), but rejected if the voyage has changed (FR-83). */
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

    /** Holds a voyage whose vessel has reached the safe point at the end of an exit-and-hold leg (FR-73). */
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

    /** Records a progress update from the Vessel Operator (FR-58). */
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

    /** Returns the active voyage of the operator's own vessel (FR-51, FR-60). */
    public Optional<Voyage> myActiveVoyage() {
        User operator = AccessControl.requireRole(auth.currentUser(), Role.VESSEL_OPERATOR);
        Vessel vessel = operatorsVessel(operator);
        return voyages.findByVessel(vessel.getVesselId()).stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .findFirst();
    }

    /** Completes a voyage whose vessel has reached its destination port, for the simulated clock (FR-59). */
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

    /** Completes a voyage whose vessel has reached its destination (FR-59). */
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

    /** Tells whether the vessel is at the voyage's destination port (FR-14). */
    public boolean isAtDestination(Voyage voyage) {
        return voyage.getDestination() != null
                && PortProximity.isAt(voyage.getVessel().getPosition(), voyage.getDestination().getLocation(),
                        positions.toleranceNm());
    }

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

    /** Holds a voyage because its vessel ran out of fuel, for the simulated clock (FR-78). */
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

    private void markOverridden(Voyage voyage, User dispatcher, String reason) {
        RouteStatus before = voyage.getRouteStatus();
        voyage.override(reason);
        voyage.setRouteMessage("Overridden: " + reason);
        addEvent(voyage, dispatcher, VoyageEventType.OVERRIDDEN, reason);
        audit.record(dispatcher, AuditEntityType.VOYAGE, voyage.getVoyageId(), "OVERRIDE", before.name(), RouteStatus.OVERRIDDEN.name());
    }

    private void startForTheExitLeg(Voyage voyage, User dispatcher) {
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        Vessel vessel = voyage.getVessel();
        if (vessel.getStatus() != VesselStatus.UNDER_ASSISTANCE) {
            vessel.setStatus(VesselStatus.ON_VOYAGE);
            vessels.save(vessel);
        }
        addEvent(voyage, dispatcher, VoyageEventType.STARTED, "Started for the exit leg only");
    }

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

    /** Returns the port a vessel is at, if any (FR-14). */
    public Optional<Port> originPortOf(int vesselId) {
        AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER);
        return portAt(loadVessel(vesselId));
    }

    private Optional<Port> portAt(Vessel vessel) {
        return PortProximity.portAt(vessel.getPosition(), ports.findAll(), Port::getLocation, positions.toleranceNm());
    }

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

    private static boolean started(Voyage voyage) {
        return voyage.getHistory().stream().anyMatch(e -> e.getEventType() == VoyageEventType.STARTED);
    }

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

    private static Voyage keepMessage(Voyage source, Voyage saved) {
        saved.setRouteMessage(source.getRouteMessage());
        return saved;
    }

    private Voyage published(Voyage voyage) {
        events.publish(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage));
        return voyage;
    }
}
