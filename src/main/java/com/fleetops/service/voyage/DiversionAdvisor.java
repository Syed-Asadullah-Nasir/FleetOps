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
 * FR-28, FR-68, FR-69, FR-73, FR-79). It only suggests: it never saves or changes a voyage, so nothing moves
 * until the Dispatcher confirms an option through {@link VoyageService} (FR-27 to FR-30).
 *
 * <p>The start is the planned origin port before the voyage has started, otherwise the vessel's position.
 * <ol>
 *   <li>Start outside every active area and a route exists: nothing to choose.</li>
 *   <li>Start outside, no route: the ports reachable without entering an area, nearest by route
 *       recommended, and always holding position.</li>
 *   <li>Start inside an area and the exit route reaches the destination: request the exit route; when the
 *       start is the vessel's own position, exiting to hold at the nearest safe point and holding here (dangerous)
 *       are listed too, none recommended.</li>
 *   <li>Start inside, destination inside an area or unreachable: the original destination, the other ports
 *       and, when the start is the vessel's own position (a started voyage, or one planned from the current
 *       position, whether Planned, Held or In transit), exiting to hold at the nearest safe point (see
 *       {@link VoyageService#exitAndHold}), ranked by distance inside areas and then total
 *       distance; the first is recommended even if it needs an override for an area. Holding inside the
 *       area comes last and is marked dangerous.</li>
 *   <li>Start inside and no safe water: the ports ranked the same way, the first recommended.</li>
 *   <li>Nothing reachable, or no fuel on board: only holding.</li>
 *   <li>Fuel on board but no option within the fuel range: holding is recommended, the others need an
 *       override, and the message gives the range and asks for assistance.</li>
 * </ol>
 * A vessel that is already at a port (within the position tolerance) is never offered that port, and a vessel
 * already at its destination gets {@link Situation#AT_DESTINATION} with no options.
 * A port inside an active area or beyond the fuel range needs an override with a written reason (FR-29,
 * FR-79). The recommended option is always the first ranked one within the fuel range, so the system never
 * recommends a port the fuel cannot reach.
 *
 * <p>This class checks no role, because the no-route alert uses it for whoever caused the change;
 * {@link VoyageService#recommendDiversion(int)} is the Dispatcher's entry point (NFR-11).
 */
public class DiversionAdvisor {

    /**
     * Distances inside areas are compared in steps of this size, in nautical miles, so that options which
     * sail the same exit leg count as equal and a port then ranks before exiting to hold.
     */
    static final double INSIDE_STEP_NM = 0.1;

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
        Context c = new Context(voyage, start(voyage), fuel.rangeNm(voyage.getVessel()), routing.positionToleranceNm());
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
        try {
            routing.calculateExitFrom(c.start, voyage.getDestination());
            return new DiversionRecommendation(Situation.EXIT_ROUTE_EXISTS, exitRouteAlternatives(c), c.rangeNm,
                    c.vessel.getName() + " is inside a restricted area and can reach " + voyage.getDestination().getName()
                            + " after the exit leg. Request an exit route (FR-68).");
        } catch (NoRouteAvailableException blocked) {
            return inside(c);
        }
    }

    // --- rule 2: start outside every active area -----------------------------------------------------

    private DiversionRecommendation outside(Context c, String cause) {
        if (!hasFuel(c.vessel)) {
            return onlyHold(c, holdOutside(c), c.vessel.getName() + " has no fuel on board. " + ASSISTANCE);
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
            return onlyHold(c, holdOutside(c), "No port can be reached without entering an active restricted area ("
                    + cause + "). Hold position until a restricted area changes (FR-73).");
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
        List<DiversionOption> options = categorise(ranked, holdOutside(c));
        String message = "No route to " + target.getName() + " (" + cause + "). " + recommendation(c, options);
        return new DiversionRecommendation(Situation.OUTSIDE_BLOCKED, options, c.rangeNm, message);
    }

    private DiversionOption holdOutside(Context c) {
        return hold(c, "Hold position: no fuel is used, the voyage resumes when a zone changes (FR-73).");
    }

    // --- rules 4 and 5: start inside an active area --------------------------------------------------

    private DiversionRecommendation inside(Context c) {
        DiversionOption holdHere = hold(c, "Hold here: dangerous, the vessel stays inside the restricted area.");
        if (!hasFuel(c.vessel)) {
            return onlyHold(c, holdHere, c.vessel.getName() + " has no fuel on board. " + ASSISTANCE);
        }
        RouteResult exitLeg = exitLeg(c.start);
        boolean safeWater = exitLeg != null;
        List<DiversionOption> ranked = new ArrayList<>();
        for (Port port : candidates(c, true)) {
            portInside(c, port, safeWater).ifPresent(ranked::add);
        }
        if (safeWater && startsAtTheVessel(c.voyage)) {
            ranked.add(exitAndHold(c, exitLeg));
        }
        if (ranked.isEmpty()) {
            return onlyHold(c, holdHere, "No port can be reached through the navigable water. Hold position and request assistance.");
        }
        ranked.sort(Comparator.comparingLong((DiversionOption o) -> Math.round(o.insideZonesNm() / INSIDE_STEP_NM))
                .thenComparingInt(o -> o.kind() == Kind.EXIT_AND_HOLD ? 1 : 0)
                .thenComparingDouble(DiversionOption::totalNm));
        Situation situation = safeWater ? Situation.INSIDE_BLOCKED : Situation.NO_SAFE_WATER;
        String opening = safeWater
                ? c.vessel.getName() + " is inside a restricted area and cannot reach " + c.voyage.getDestination().getName()
                        + " after the exit leg. "
                : c.vessel.getName() + " is inside a restricted area with no safe water: every way out leads through restricted areas. ";
        List<DiversionOption> options = categorise(ranked, holdHere);
        return new DiversionRecommendation(situation, options, c.rangeNm, opening + recommendation(c, options));
    }

    /**
     * Rule 3: the exit route reaches the destination, so the Dispatcher's main action is to request it. When
     * the options start at the vessel's own position, exiting to hold outside the zone and holding here
     * (dangerous) are listed as well, so the Dispatcher can also stop the vessel outside the zone. None of them
     * is recommended.
     */
    private List<DiversionOption> exitRouteAlternatives(Context c) {
        if (!startsAtTheVessel(c.voyage) || !hasFuel(c.vessel)) {
            return List.of();
        }
        RouteResult exitLeg = exitLeg(c.start);
        if (exitLeg == null) {
            return List.of();
        }
        DiversionOption exit = exitAndHold(c, exitLeg);
        DiversionOption holdHere = hold(c, "Hold here: dangerous, the vessel stays inside the restricted area.");
        return List.of(exit.with(exit.overrideRequired() ? DiversionCategory.NEEDS_OVERRIDE : DiversionCategory.HOLD,
                exit.reason()), holdHere);
    }

    private DiversionOption exitAndHold(Context c, RouteResult exitLeg) {
        double insideNm = routing.insideZonesNm(exitLeg);
        FuelCheck check = fuel.check(exitLeg, c.vessel);
        return new DiversionOption(DiversionCategory.HOLD, Kind.EXIT_AND_HOLD, null, exitLeg, insideNm, check,
                !check.isSufficient(), "Exit the restricted area and hold at the nearest safe point outside it: "
                        + distances(exitLeg, insideNm) + ". The vessel stops there; nothing else changes until you confirm."
                        + fuelNote(check));
    }

    /**
     * Puts the categories on the ranked options. The first option within the fuel range is recommended and
     * moved to the front; it may still need an override for a restricted area. If no option is within the
     * fuel range, holding is recommended instead (rule 7). The others keep their order; the hold comes last
     * unless it is recommended.
     */
    private static List<DiversionOption> categorise(List<DiversionOption> ranked, DiversionOption hold) {
        int pick = -1;
        for (int i = 0; i < ranked.size() && pick < 0; i++) {
            if (ranked.get(i).withinFuelRange()) {
                pick = i;
            }
        }
        List<DiversionOption> options = new ArrayList<>();
        if (pick < 0) {
            options.add(hold.with(DiversionCategory.RECOMMENDED, hold.reason()));
        } else {
            options.add(ranked.get(pick).with(DiversionCategory.RECOMMENDED, ranked.get(pick).reason()));
        }
        for (int i = 0; i < ranked.size(); i++) {
            if (i != pick) {
                options.add(ranked.get(i).with(rest(ranked.get(i)), ranked.get(i).reason()));
            }
        }
        if (pick >= 0) {
            options.add(hold);
        }
        return options;
    }

    /** The end of the message: the recommended option, or the fuel range and the call for assistance. */
    private static String recommendation(Context c, List<DiversionOption> options) {
        DiversionOption first = options.get(0);
        if (first.kind() == Kind.HOLD_HERE) {
            return String.format(Locale.ROOT, "No option is within the fuel range of %.1f NM. ", c.rangeNm) + ASSISTANCE;
        }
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
        boolean original = port.equals(c.voyage.getDestination());
        StringBuilder reason = new StringBuilder(original ? "Original destination" : "Port");
        reason.append(portInZone ? ", inside a restricted area" : ", outside every restricted area");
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

    private DiversionRecommendation onlyHold(Context c, DiversionOption hold, String message) {
        return new DiversionRecommendation(Situation.NOTHING_REACHABLE, List.of(hold.with(DiversionCategory.RECOMMENDED, hold.reason())),
                c.rangeNm, message);
    }

    private DiversionOption hold(Context c, String reason) {
        RouteResult here = RouteResult.of(List.of(c.start), 0);
        return new DiversionOption(DiversionCategory.HOLD, Kind.HOLD_HERE, null, here, 0.0, fuel.check(here, c.vessel), false,
                reason);
    }

    /** Category of an option that is not the recommended one. */
    private static DiversionCategory rest(DiversionOption o) {
        if (o.overrideRequired()) {
            return DiversionCategory.NEEDS_OVERRIDE;
        }
        return o.kind() == Kind.PORT ? DiversionCategory.AVAILABLE : DiversionCategory.HOLD;
    }

    private static String label(DiversionOption o) {
        return switch (o.kind()) {
            case PORT -> o.port().getName();
            case EXIT_AND_HOLD -> "exit and hold at the nearest safe point";
            case HOLD_HERE -> "hold position";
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

    /** What every rule needs: the voyage, its vessel, the start, the fuel range and the position tolerance. */
    private record Context(Voyage voyage, Vessel vessel, GeoPoint start, double rangeNm, double toleranceNm) {

        Context(Voyage voyage, GeoPoint start, double rangeNm, double toleranceNm) {
            this(voyage, voyage.getVessel(), start, rangeNm, toleranceNm);
        }
    }
}
