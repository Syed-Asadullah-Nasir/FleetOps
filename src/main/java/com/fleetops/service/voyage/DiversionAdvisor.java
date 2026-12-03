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

/** Works out the options for a voyage without a route (FR-27, FR-28, FR-90). */
public class DiversionAdvisor {

    static final double INSIDE_STEP_NM = 0.1;
    static final int MAX_SHELTERS = 5;

    private static final Comparator<DiversionOption> RANK = Comparator
            .comparingLong((DiversionOption o) -> Math.round(o.insideZonesNm() / INSIDE_STEP_NM))
            .thenComparingLong(o -> Math.round(o.totalNm() / INSIDE_STEP_NM))
            .thenComparingInt(o -> o.kind() == Kind.PORT ? 0 : 1)
            .thenComparingDouble(DiversionOption::totalNm);

    private final RoutingService routing;
    private final PortRepository ports;
    private final FuelService fuel;

    /** Creates the advisor. */
    public DiversionAdvisor(RoutingService routing, PortRepository ports, FuelService fuel) {
        this.routing = Objects.requireNonNull(routing, "routing");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.fuel = Objects.requireNonNull(fuel, "fuel");
    }

    /** Works out the options for a voyage. */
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
                // Not offered: unreachable without entering an active area (FR-28).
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

        // No holding at sea inside a zone, only at a port or before departure.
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

    private Optional<RouteResult> exitRouteToDestination(Context c) {
        try {
            return Optional.of(routing.calculateExitFrom(c.start, c.voyage.getDestination()));
        } catch (NoRouteAvailableException blocked) {
            return Optional.empty();
        }
    }

    private DiversionOption requestExitRoute(Context c, RouteResult route) {
        double insideNm = routing.insideZonesNm(route);
        FuelCheck check = fuel.check(route, c.vessel);
        Port destination = c.voyage.getDestination();
        return new DiversionOption(DiversionCategory.AVAILABLE, Kind.REQUEST_EXIT_ROUTE, destination, route, insideNm, check,
                false, "Request the exit route to " + destination.getName() + " (FR-68): leave the restricted area by its "
                        + "nearest edge and sail on to the destination: " + distances(route, insideNm) + "." + fuelNote(check));
    }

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

    private DiversionOption exitAndHold(Context c, RouteResult exitLeg) {
        double insideNm = routing.insideZonesNm(exitLeg);
        FuelCheck check = fuel.check(exitLeg, c.vessel);
        return new DiversionOption(DiversionCategory.HOLD, Kind.EXIT_AND_HOLD, null, exitLeg, insideNm, check,
                !check.isSufficient(), "Exit the restricted area and hold at the nearest point outside every area, in the "
                        + "direction with the least distance inside them: " + distances(exitLeg, insideNm)
                        + ". The vessel stops there; nothing else changes until you confirm." + fuelNote(check));
    }

    private RouteResult exitLeg(GeoPoint start) {
        try {
            RouteResult leg = routing.calculateExitFrom(start, null);
            return leg.getPoints().size() > 1 ? leg : null;
        } catch (NoRouteAvailableException noWayOut) {
            return null;
        }
    }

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

    private DiversionOption stayOrHold(Context c) {
        if (c.dockedAt == null) {
            return hold(c, "Hold position: no fuel is used, the voyage resumes when a zone changes (FR-73).");
        }
        RouteResult here = RouteResult.of(List.of(c.start), 0);
        return new DiversionOption(DiversionCategory.HOLD, Kind.STAY_AT_PORT, c.dockedAt, here, 0.0,
                fuel.check(here, c.vessel), false, "Stay at " + c.dockedAt.getName()
                        + ": no fuel is used, the voyage resumes when a zone changes (FR-73).");
    }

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

    private Port portAt(GeoPoint position, double toleranceNm) {
        return PortProximity.portAt(position, ports.findAll().stream().filter(Port::isActive).toList(), Port::getLocation,
                toleranceNm).orElse(null);
    }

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

    private static boolean startsAtTheVessel(Voyage voyage) {
        return started(voyage) || voyage.getOrigin() == null;
    }

    private record Context(Voyage voyage, Vessel vessel, GeoPoint start, double rangeNm, double toleranceNm, Port dockedAt) {

        Context(Voyage voyage, GeoPoint start, double rangeNm, double toleranceNm, Port dockedAt) {
            this(voyage, voyage.getVessel(), start, rangeNm, toleranceNm, dockedAt);
        }
    }
}
