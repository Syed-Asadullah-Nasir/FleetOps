package com.fleetops.service.voyage;

import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.repository.PortRepository;
import com.fleetops.service.fleet.PortProximity;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import com.fleetops.strategy.route.RouteResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Works out the options for a voyage that has no route, in categories, with a fuel check on each (FR-27,
 * FR-28, FR-68, FR-69, FR-73, FR-79; approved extension FR-90). It only suggests: it never saves or changes a
 * voyage, so nothing moves until the Dispatcher confirms an option through {@link VoyageService}
 * (FR-27 to FR-30).
 *
 * <p>The start is the planned origin port before the voyage has started, otherwise the vessel's position.
 * <ol>
 *   <li>Start outside every area and a route exists: nothing to choose.</li>
 *   <li>Start outside, no route: the ports reachable without entering an area, nearest by route
 *       recommended; holding position, or staying at the port the vessel is at; and always "proceed through
 *       the restricted area" (a Dispatcher override).</li>
 *   <li>Start inside an area, at sea (the vessel's own position): there is no "hold position", because a
 *       vessel cannot stay in a restricted area. The options are the best five shelter ports (the least
 *       distance inside the areas, then the shortest, routed by the least-exposure router), exiting to hold at
 *       the point outside every area with the least distance inside them, requesting the exit route to the
 *       destination when it reaches it (FR-68, never recommended), and proceeding through the restricted area
 *       to the destination (never recommended). The recommended option is the first shelter port or exit within
 *       the fuel range.</li>
 *   <li>Start inside an area, docked at a port: as above, but the port is not offered and "stay at port"
 *       takes the place of nothing else; there is no "hold position".</li>
 *   <li>Start inside an area and not the vessel's own position (a planned voyage from a port): the same
 *       ports and proceeding through, and holding.</li>
 *   <li>Fuel on board but no option within the fuel range: holding is recommended where it is offered, the
 *       others need an override, and the message gives the range and asks for assistance.</li>
 * </ol>
 * A port inside an active area or beyond the fuel range needs an override with a written reason (FR-29,
 * FR-79). The recommended option is always the first ranked one within the fuel range, so the system never
 * recommends a port the fuel cannot reach. A vessel that is already at a port (within the position tolerance)
 * is never offered that port, and a vessel already at its destination gets {@link Situation#AT_DESTINATION}
 * with no options.
 *
 * <p>This class checks no role, because the no-route alert uses it for whoever caused the change;
 * {@link VoyageService#recommendDiversion(int)} is the Dispatcher's entry point (NFR-11).
 */
public class DiversionAdvisor {

    /**
     * Distances inside areas and total distances are compared in steps of this size, in nautical miles, so
     * that options of about the same length count as equal.
     */
    static final double INSIDE_STEP_NM = 0.1;

    /** The most shelter ports listed for a vessel inside an area. */
    static final int MAX_SHELTERS = 5;

    /** Table order: the fewest nautical miles inside areas, then the shortest, then a port before an exit. */
    private static final Comparator<DiversionOption> RANK = Comparator
            .comparingLong((DiversionOption o) -> Math.round(o.insideZonesNm() / INSIDE_STEP_NM))
            .thenComparingLong(o -> Math.round(o.totalNm() / INSIDE_STEP_NM))
            .thenComparingInt(o -> o.kind() == Kind.PORT ? 0 : 1)
            .thenComparingDouble(DiversionOption::totalNm);

    private final RoutingService routing;
    private final PortRepository ports;
    private final FuelService fuel;

    /**
     * Creates the advisor.
     *
     * @param routing calculates the routes
     * @param ports where the ports are stored
     * @param fuel checks the fuel of each option
     */
    public DiversionAdvisor(RoutingService routing, PortRepository ports, FuelService fuel) {
        this.routing = Objects.requireNonNull(routing, "routing");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.fuel = Objects.requireNonNull(fuel, "fuel");
    }

    /**
     * Works out the options for a voyage.
     *
     * @param voyage the voyage
     * @return the situation, the options in ranked order with the recommended one first, the fuel range and
     *         a message
     * @throws com.fleetops.exception.ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public DiversionRecommendation advise(Voyage voyage) {
        Objects.requireNonNull(voyage, "voyage");
        GeoPoint start = start(voyage);
        double tolerance = routing.positionToleranceNm();
        Port dockedAt = startsAtTheVessel(voyage) ? portAt(start, tolerance) : null;
        Context c = new Context(voyage, start, fuel.rangeNm(voyage.getVessel()), tolerance, dockedAt);
        if (startsAtTheVessel(voyage) && PortProximity.isAt(c.start, voyage.getDestination().getLocation(), c.toleranceNm)) {
            return new DiversionRecommendation(Situation.AT_DESTINATION, List.of(), c.rangeNm,
                    c.vessel.getName() + " is already at " + voyage.getDestination().getName() + ".");
        }
        if (!routing.isInsideActiveZone(c.start)) {
            try {
                route(voyage, voyage.getDestination());
                return new DiversionRecommendation(Situation.ROUTE_EXISTS, List.of(), c.rangeNm,
                        "A route to " + voyage.getDestination().getName() + " exists. Recalculate the route (FR-30).");
            } catch (NoRouteAvailableException blocked) {
                return outside(c, blocked.getReason());
            }
        }
        return inside(c);
    }

    // --- start outside every active area -------------------------------------------------------------

    private DiversionRecommendation outside(Context c, String cause) {
        List<DiversionOption> others = proceedThrough(c).map(List::of).orElse(List.of());
        DiversionOption stay = stayOrHold(c);
        if (!hasFuel(c.vessel)) {
            return onlyHold(c, stay, others, c.vessel.getName() + " has no fuel on board. " + ASSISTANCE);
        }
        List<DiversionOption> reachable = new ArrayList<>();
        for (Port port : candidates(c, false)) {
            try {
                RouteResult route = route(c.voyage, port);
                FuelCheck check = fuel.check(route, c.vessel);
                reachable.add(new DiversionOption(DiversionCategory.AVAILABLE, Kind.PORT, port, route, 0.0, check,
                        !check.isSufficient(), ""));
            } catch (NoRouteAvailableException unreachable) {
                // not offered: it cannot be reached without entering an active area (FR-28)
            }
        }
        if (reachable.isEmpty()) {
            return onlyHold(c, stay, others, "No port can be reached without entering an active restricted area ("
                    + cause + "). " + stay.reason());
        }
        reachable.sort(Comparator.comparingDouble(DiversionOption::totalNm));
        Port target = c.voyage.getDestination();
        DiversionOption nearestToTarget = reachable.stream()
                .min(Comparator.comparingDouble((DiversionOption o) -> o.port().getLocation().distanceNmTo(target.getLocation()))
                        .thenComparingDouble(DiversionOption::totalNm))
                .orElseThrow();
        List<DiversionOption> ranked = new ArrayList<>();
        for (int i = 0; i < reachable.size(); i++) {
            DiversionOption o = reachable.get(i);
            String role = i == 0 ? "Nearest reachable port" : "Reachable port";
            if (o == nearestToTarget) {
                role += (i == 0 ? ", also the" : ", the") + String.format(Locale.ROOT, " one nearest to %s (%.1f NM from it)",
                        target.getName(), o.port().getLocation().distanceNmTo(target.getLocation()));
            }
            ranked.add(o.with(o.category(), role + ": " + distances(o) + "." + fuelNote(o)));
        }
        List<DiversionOption> options = categorise(ranked, others, stay);
        String message = "No route to " + target.getName() + " (" + cause + "). " + recommendation(c, options);
        return new DiversionRecommendation(Situation.OUTSIDE_BLOCKED, options, c.rangeNm, message);
    }

    // --- start inside an active area -----------------------------------------------------------------

    private DiversionRecommendation inside(Context c) {
        boolean atVessel = startsAtTheVessel(c.voyage);
        RouteResult exitLeg = exitLeg(c.start);
        boolean safeWater = exitLeg != null;
        Optional<RouteResult> exitToDestination = atVessel ? exitRouteToDestination(c) : Optional.empty();

        List<DiversionOption> shelters = new ArrayList<>();
        for (Port port : candidates(c, false)) {
            portInside(c, port, safeWater).ifPresent(shelters::add);
        }
        shelters.sort(RANK);
        List<DiversionOption> ranked = new ArrayList<>(shelters.subList(0, Math.min(MAX_SHELTERS, shelters.size())));
        if (safeWater && atVessel) {
            ranked.add(exitAndHold(c, exitLeg));
        }
        ranked.sort(RANK);

        List<DiversionOption> others = new ArrayList<>();
        exitToDestination.ifPresent(route -> others.add(requestExitRoute(c, route)));
        proceedThrough(c).ifPresent(others::add);

        // A vessel cannot stay inside a restricted area at sea, so there is no hold there; a docked vessel
        // can stay at its port, and a voyage planned from a port can still be held.
        DiversionOption hold = !atVessel ? hold(c, "Hold the voyage: the vessel stays where it is, the voyage resumes when a zone changes (FR-73).")
                : c.dockedAt != null ? stayOrHold(c) : null;

        Situation situation = exitToDestination.isPresent() ? Situation.EXIT_ROUTE_EXISTS
                : safeWater ? Situation.INSIDE_BLOCKED : Situation.NO_SAFE_WATER;
        String opening = exitToDestination.isPresent()
                ? c.vessel.getName() + " is inside a restricted area and can reach " + c.voyage.getDestination().getName()
                        + " after the exit leg (request it, or take shelter first). "
                : safeWater
                        ? c.vessel.getName() + " is inside a restricted area and cannot reach " + c.voyage.getDestination().getName()
                                + " after the exit leg. "
                        : c.vessel.getName() + " is inside a restricted area with no safe water: every way out leads through restricted areas. ";
        List<DiversionOption> options = categorise(ranked, others, hold);
        return new DiversionRecommendation(situation, options, c.rangeNm, opening + recommendation(c, options));
    }

    /** The exit route to the destination (FR-68), or empty if there is none. */
    private Optional<RouteResult> exitRouteToDestination(Context c) {
        try {
            return Optional.of(routing.calculateExitFrom(c.start, c.voyage.getDestination()));
        } catch (NoRouteAvailableException blocked) {
            return Optional.empty();
        }
    }

    /** "Request exit route" (FR-68): never recommended, so it is not part of the ranking for the recommendation. */
    private DiversionOption requestExitRoute(Context c, RouteResult route) {
        double insideNm = routing.insideZonesNm(route);
        FuelCheck check = fuel.check(route, c.vessel);
        Port destination = c.voyage.getDestination();
        return new DiversionOption(DiversionCategory.AVAILABLE, Kind.REQUEST_EXIT_ROUTE, destination, route, insideNm, check,
                false, "Request the exit route to " + destination.getName() + " (FR-68): leave the restricted area by its "
                        + "nearest edge and sail on to the destination: " + distances(route, insideNm) + "." + fuelNote(check));
    }

    /**
     * "Proceed through the restricted area" to the destination: a Dispatcher override (FR-29). The path
     * sails the fewest nautical miles inside the areas, then the shortest. Never recommended; empty if not even
     * the navigable water connects the start and the destination.
     */
    private Optional<DiversionOption> proceedThrough(Context c) {
        Port destination = c.voyage.getDestination();
        try {
            RouteResult route = routing.calculateMinExposure(c.start, destination);
            double insideNm = routing.insideZonesNm(route);
            FuelCheck check = fuel.check(route, c.vessel);
            return Optional.of(new DiversionOption(DiversionCategory.NEEDS_OVERRIDE, Kind.PROCEED_THROUGH, destination,
                    route, insideNm, check, true, "Proceed through the restricted area to " + destination.getName()
                            + ": dangerous, a Dispatcher override that needs a written reason (FR-29): "
                            + distances(route, insideNm) + "." + fuelNote(check)));
        } catch (NoRouteAvailableException none) {
            return Optional.empty();
        }
    }

    /**
     * Puts the categories on the options. The first ranked option (a shelter port or exiting to hold) within
     * the fuel range is recommended and moved to the front; it may still need an override for a restricted
     * area. If none is within the fuel range, holding is recommended where it is offered (otherwise nothing
     * is). The others follow ordered by distance inside areas, then total distance; "request exit route" and
     * "proceed through" are never recommended. A hold comes last unless it is recommended.
     */
    private static List<DiversionOption> categorise(List<DiversionOption> ranked, List<DiversionOption> others,
            DiversionOption hold) {
        int pick = -1;
        for (int i = 0; i < ranked.size() && pick < 0; i++) {
            if (ranked.get(i).withinFuelRange()) {
                pick = i;
            }
        }
        List<DiversionOption> options = new ArrayList<>();
        if (pick >= 0) {
            options.add(ranked.get(pick).with(DiversionCategory.RECOMMENDED, ranked.get(pick).reason()));
        } else if (hold != null) {
            options.add(hold.with(DiversionCategory.RECOMMENDED, hold.reason()));
        }
        List<DiversionOption> rest = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            if (i != pick) {
                rest.add(ranked.get(i));
            }
        }
        rest.addAll(others);
        rest.sort(RANK);
        for (DiversionOption o : rest) {
            options.add(o.with(rest(o), o.reason()));
        }
        if (hold != null && pick >= 0) {
            options.add(hold);
        }
        return options;
    }

    /** The end of the message: the recommended option, or the fuel range and the call for assistance. */
    private static String recommendation(Context c, List<DiversionOption> options) {
        Optional<DiversionOption> recommended = options.stream()
                .filter(o -> o.category() == DiversionCategory.RECOMMENDED).findFirst();
        boolean holds = options.stream().anyMatch(o -> o.kind() == Kind.HOLD_HERE || o.kind() == Kind.STAY_AT_PORT);
        if (recommended.isEmpty() || recommended.get().kind() == Kind.HOLD_HERE
                || recommended.get().kind() == Kind.STAY_AT_PORT) {
            return String.format(Locale.ROOT, "No option is within the fuel range of %.1f NM. ", c.rangeNm)
                    + (holds ? ASSISTANCE : ASSISTANCE_WITHOUT_HOLD);
        }
        DiversionOption first = recommended.get();
        return "Recommended: " + label(first) + " (" + distances(first) + ")."
                + (first.overrideRequired() ? " It needs an override with a written reason (FR-29)." : "");
    }

    /** The least-exposure option to a port, for a start inside an area; empty if the water has no way there. */
    private Optional<DiversionOption> portInside(Context c, Port port, boolean safeWater) {
        RouteResult route;
        try {
            route = routing.calculateLeastExposure(c.start, port);
        } catch (NoRouteAvailableException noWater) {
            return Optional.empty();
        }
        double insideNm = routing.insideZonesNm(route);
        boolean portInZone = routing.isInsideActiveZone(port.getLocation());
        FuelCheck check = fuel.check(route, c.vessel);
        StringBuilder reason = new StringBuilder("Shelter at ").append(port.getName());
        reason.append(portInZone ? ", a port inside a restricted area" : ", a port outside every restricted area");
        boolean entersZone = routing.entersActiveZone(route);
        if (!safeWater) {
            reason.append("; no safe water, so the route crosses restricted areas");
        } else if (entersZone && !portInZone) {
            reason.append("; the route crosses a restricted area after the exit leg");
        }
        reason.append(": ").append(distances(route, insideNm)).append('.');
        if (entersZone) {
            reason.append(" Needs an override with a written reason (FR-29).");
        }
        reason.append(fuelNote(check));
        boolean overrideRequired = entersZone || !check.isSufficient();
        return Optional.of(new DiversionOption(DiversionCategory.AVAILABLE, Kind.PORT, port, route, insideNm, check,
                overrideRequired, reason.toString()));
    }

    /**
     * Exiting to hold outside the restricted areas: the leg to the point outside every active area, in any
     * direction, with the least distance inside the areas (plus the small margin around them).
     */
    private DiversionOption exitAndHold(Context c, RouteResult exitLeg) {
        double insideNm = routing.insideZonesNm(exitLeg);
        FuelCheck check = fuel.check(exitLeg, c.vessel);
        return new DiversionOption(DiversionCategory.HOLD, Kind.EXIT_AND_HOLD, null, exitLeg, insideNm, check,
                !check.isSufficient(), "Exit the restricted area and hold at the nearest point outside every area, in the "
                        + "direction with the least distance inside them: " + distances(exitLeg, insideNm)
                        + ". The vessel stops there; nothing else changes until you confirm." + fuelNote(check));
    }

    /** The exit leg alone, or {@code null} if there is no safe water to exit to. */
    private RouteResult exitLeg(GeoPoint start) {
        try {
            RouteResult leg = routing.calculateExitFrom(start, null);
            return leg.getPoints().size() > 1 ? leg : null;
        } catch (NoRouteAvailableException noWayOut) {
            return null;
        }
    }

    // --- shared steps --------------------------------------------------------------------------------

    private static final String ASSISTANCE = "Hold position; the Operator should request assistance (refuelling).";

    private static final String ASSISTANCE_WITHOUT_HOLD = "The Operator should request assistance (refuelling).";

    private DiversionRecommendation onlyHold(Context c, DiversionOption hold, List<DiversionOption> others, String message) {
        List<DiversionOption> options = new ArrayList<>();
        options.add(hold.with(DiversionCategory.RECOMMENDED, hold.reason()));
        others.stream().sorted(RANK).forEach(o -> options.add(o.with(rest(o), o.reason())));
        return new DiversionRecommendation(Situation.NOTHING_REACHABLE, options, c.rangeNm, message);
    }

    private DiversionOption hold(Context c, String reason) {
        RouteResult here = RouteResult.of(List.of(c.start), 0);
        return new DiversionOption(DiversionCategory.HOLD, Kind.HOLD_HERE, null, here, 0.0, fuel.check(here, c.vessel), false,
                reason);
    }

    /** "Stay at port" for a docked vessel, otherwise "Hold position" (outside every area). */
    private DiversionOption stayOrHold(Context c) {
        if (c.dockedAt == null) {
            return hold(c, "Hold position: no fuel is used, the voyage resumes when a zone changes (FR-73).");
        }
        RouteResult here = RouteResult.of(List.of(c.start), 0);
        return new DiversionOption(DiversionCategory.HOLD, Kind.STAY_AT_PORT, c.dockedAt, here, 0.0,
                fuel.check(here, c.vessel), false, "Stay at " + c.dockedAt.getName()
                        + ": no fuel is used, the voyage resumes when a zone changes (FR-73).");
    }

    /** Category of an option that is not the recommended one. */
    private static DiversionCategory rest(DiversionOption o) {
        if (o.overrideRequired()) {
            return DiversionCategory.NEEDS_OVERRIDE;
        }
        return o.kind() == Kind.PORT || o.kind() == Kind.REQUEST_EXIT_ROUTE ? DiversionCategory.AVAILABLE
                : DiversionCategory.HOLD;
    }

    private static String label(DiversionOption o) {
        return switch (o.kind()) {
            case PORT -> o.port().getName();
            case EXIT_AND_HOLD -> "exit and hold at the nearest point outside the areas";
            case HOLD_HERE -> "hold position";
            case STAY_AT_PORT -> "stay at " + o.port().getName();
            case REQUEST_EXIT_ROUTE -> "request the exit route to " + o.port().getName();
            case PROCEED_THROUGH -> "proceed through the restricted area to " + o.port().getName();
        };
    }

    private static String distances(DiversionOption o) {
        return distances(o.route(), o.insideZonesNm()) + String.format(Locale.ROOT, ", %.1f t", o.fuel().estimateT());
    }

    private static String distances(RouteResult route, double insideNm) {
        return insideNm > 0
                ? String.format(Locale.ROOT, "%.1f NM in total, %.1f NM inside restricted areas", route.getDistanceNm(), insideNm)
                : String.format(Locale.ROOT, "%.1f NM", route.getDistanceNm());
    }

    private static String fuelNote(DiversionOption o) {
        return fuelNote(o.fuel());
    }

    private static String fuelNote(FuelCheck check) {
        return check.isSufficient()
                ? String.format(Locale.ROOT, " Fuel: %.1f t needed, %.1f t on board, %.1f t reserve.", check.estimateT(),
                        check.onBoardT(), check.reserveT())
                : String.format(Locale.ROOT, " Beyond the fuel range: %.1f t needed with the reserve, %.1f t on board; only"
                        + " through an override with a written reason (FR-79).", check.requiredT(), check.onBoardT());
    }

    private static boolean hasFuel(Vessel vessel) {
        return vessel.getFuelCurrentT() > 0;
    }

    /** The active port a position is at, or {@code null}. */
    private Port portAt(GeoPoint position, double toleranceNm) {
        return PortProximity.portAt(position, ports.findAll().stream().filter(Port::isActive).toList(), Port::getLocation,
                toleranceNm).orElse(null);
    }

    /**
     * Active ports other than the planned origin and the port the vessel is already at (within the position
     * tolerance); the current destination only if asked for.
     */
    private List<Port> candidates(Context c, boolean withDestination) {
        Voyage voyage = c.voyage;
        List<Port> result = new ArrayList<>();
        for (Port port : ports.findAll()) {
            boolean destination = port.equals(voyage.getDestination());
            boolean plannedOrigin = !started(voyage) && voyage.getOrigin() != null
                    && port.equals(voyage.getOrigin());
            boolean here = PortProximity.isAt(c.start, port.getLocation(), c.toleranceNm);
            if (port.isActive() && !plannedOrigin && !here && (withDestination || !destination)) {
                result.add(port);
            }
        }
        return result;
    }

    private RouteResult route(Voyage voyage, Port port) {
        if (started(voyage) || voyage.getOrigin() == null) {
            return routing.calculate(voyage.getVessel(), port);
        }
        return routing.calculate(voyage.getOrigin(), port);
    }

    private static GeoPoint start(Voyage voyage) {
        return started(voyage) || voyage.getOrigin() == null ? voyage.getVessel().getPosition() : voyage.getOrigin().getLocation();
    }

    private static boolean started(Voyage voyage) {
        return voyage.getHistory().stream().anyMatch(e -> e.getEventType() == VoyageEventType.STARTED);
    }

    /**
     * Tells whether the options start at the vessel's own position: once the voyage has started, or before the
     * start when it was planned from the current position. Only then can the vessel sail an exit leg and hold.
     */
    private static boolean startsAtTheVessel(Voyage voyage) {
        return started(voyage) || voyage.getOrigin() == null;
    }

    /** What every rule needs: the voyage, its vessel, the start, the fuel range, the tolerance and the port it is at. */
    private record Context(Voyage voyage, Vessel vessel, GeoPoint start, double rangeNm, double toleranceNm, Port dockedAt) {

        Context(Voyage voyage, GeoPoint start, double rangeNm, double toleranceNm, Port dockedAt) {
            this(voyage, voyage.getVessel(), start, rangeNm, toleranceNm, dockedAt);
        }
    }
}
