package com.fleetops.service.voyage;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventListener;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.alert.AlertService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds conflicts of voyages and vessels and keeps their alerts up to date (FR-21, FR-26, FR-35, FR-38,
 * FR-67, FR-73, FR-81).
 *
 * <p>Every check raises the alerts whose condition holds (a duplicate is skipped by the alert service,
 * FR-44) and resolves the open alerts whose condition no longer holds (FR-81):
 * <ul>
 *   <li>No route: the voyage has no route and the routing service confirms there still is none. Once a
 *       route is possible again, for example after a restricted area was deactivated, the alert is
 *       resolved and the Dispatcher can recalculate (FR-73).</li>
 *   <li>Insufficient fuel: the fuel check of the voyage failed (FR-35).</li>
 *   <li>Restricted-area conflict: the route crosses an active restricted area, for example an overridden
 *       route; an exit leg out of an area does not count.</li>
 *   <li>Vessel inside a restricted area, critical, instead of approaching it (FR-67); approaching: within
 *       the approach distance of the alert rule (FR-40).</li>
 * </ul>
 *
 * <p>As a {@link FleetEventListener} it checks a voyage and its vessel when the voyage changed, a vessel
 * when it moved, and all voyages and vessels when a restricted area changed (FR-21).
 */
public class ConflictDetectionService implements FleetEventListener {

    /**
     * Start of the message of the critical alert raised when a vessel runs out of fuel (FR-78). Such an
     * alert is only resolved automatically once the vessel has fuel on board again.
     */
    public static final String OUT_OF_FUEL_PREFIX = "Out of fuel: ";

    private static final Logger LOGGER = Logger.getLogger(ConflictDetectionService.class.getName());

    /** Alert types that belong to a voyage. */
    private static final Set<AlertType> VOYAGE_TYPES =
            EnumSet.of(AlertType.NO_ROUTE, AlertType.LOW_FUEL, AlertType.RESTRICTED_AREA_CONFLICT);

    /** Alert types that belong to a vessel's position. */
    private static final Set<AlertType> POSITION_TYPES =
            EnumSet.of(AlertType.VESSEL_IN_RESTRICTED_AREA, AlertType.APPROACHING_RESTRICTED_AREA);

    private final AlertService alerts;
    private final RestrictedAreaRepository areas;
    private final VoyageRepository voyages;
    private final VesselRepository vessels;
    private final RoutingService routing;
    private final DiversionAdvisor advisor;

    /**
     * Creates the service.
     *
     * @param alerts raises and resolves the alerts
     * @param areas where the restricted areas are stored
     * @param voyages where voyages are stored
     * @param vessels where vessels are stored
     * @param routing tells whether a route is possible again
     * @param advisor names the recommended option in the no-route alert
     */
    public ConflictDetectionService(AlertService alerts, RestrictedAreaRepository areas, VoyageRepository voyages,
            VesselRepository vessels, RoutingService routing, DiversionAdvisor advisor) {
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.areas = Objects.requireNonNull(areas, "areas");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.routing = Objects.requireNonNull(routing, "routing");
        this.advisor = Objects.requireNonNull(advisor, "advisor");
    }

    /**
     * Checks a voyage for no route, insufficient fuel and restricted-area conflicts. A completed or
     * cancelled voyage has no conflicts any more, so its alerts are resolved.
     *
     * @param voyage the voyage
     * @return the alerts that were raised
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<Alert> checkVoyage(Voyage voyage) {
        Objects.requireNonNull(voyage, "voyage");
        Vessel vessel = voyage.getVessel();
        if (voyage.getStatus() == VoyageStatus.COMPLETED || voyage.getStatus() == VoyageStatus.CANCELLED) {
            alerts.autoResolve(vessel, a -> sameVoyage(a, voyage) && VOYAGE_TYPES.contains(a.getType()));
            return List.of();
        }
        List<Alert> raised = new ArrayList<>();
        Optional<String> noRoute = voyage.getRouteStatus() == RouteStatus.NO_ROUTE ? stillNoRoute(voyage) : Optional.empty();
        noRoute.ifPresent(reason -> raise(raised, AlertType.NO_ROUTE, withRecommendation(voyage, reason), vessel, voyage, null));
        boolean shortOfFuel = Boolean.FALSE.equals(voyage.getFuelSufficient());
        if (shortOfFuel) {
            raise(raised, AlertType.LOW_FUEL, String.format(Locale.ROOT, "Not enough fuel for voyage #%d to %s: %.1f t short.",
                    voyage.getVoyageId(), voyage.getDestination().getName(), voyage.getFuelShortfallT()), vessel, voyage, null);
        }
        Set<Integer> crossed = new HashSet<>();
        for (RestrictedArea zone : areas.findActive()) {
            if (crosses(voyage, zone)) {
                crossed.add(zone.getAreaId());
                raise(raised, AlertType.RESTRICTED_AREA_CONFLICT, "The route of voyage #" + voyage.getVoyageId() + " to "
                        + voyage.getDestination().getName() + " crosses the restricted area " + zone.getName() + ".", vessel, voyage, zone);
            }
        }
        alerts.autoResolve(vessel, a -> sameVoyage(a, voyage)
                && (a.getType() == AlertType.NO_ROUTE && noRoute.isEmpty()
                    || a.getType() == AlertType.LOW_FUEL && fuelConditionGone(a, vessel, shortOfFuel)
                    || a.getType() == AlertType.RESTRICTED_AREA_CONFLICT && !crossed.contains(areaId(a))));
        return raised;
    }

    /**
     * An out-of-fuel alert (FR-78) only goes when the vessel has fuel on board again, whatever the voyage's
     * fuel check says; any other low-fuel alert goes when the fuel check passes again (FR-35, FR-81).
     */
    private static boolean fuelConditionGone(Alert alert, Vessel vessel, boolean shortOfFuel) {
        if (alert.getMessage().startsWith(OUT_OF_FUEL_PREFIX)) {
            return vessel.getFuelCurrentT() > 0;
        }
        return !shortOfFuel;
    }

    /**
     * Checks a vessel's position against the active restricted areas: inside an area gives a critical
     * "vessel inside restricted area" alert instead of "approaching" (FR-67); within the approach distance
     * gives "approaching" (FR-38, FR-40). A retired vessel has no such alerts any more.
     *
     * @param vessel the vessel
     * @return the alerts that were raised
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<Alert> checkVessel(Vessel vessel) {
        Objects.requireNonNull(vessel, "vessel");
        if (vessel.getStatus() == VesselStatus.RETIRED) {
            alerts.autoResolve(vessel, a -> POSITION_TYPES.contains(a.getType()));
            return List.of();
        }
        double approachNm = alerts.approachDistanceNm();
        Voyage voyage = activeVoyage(vessel);
        GeoPoint position = vessel.getPosition();
        List<Alert> raised = new ArrayList<>();
        Set<Integer> inside = new HashSet<>();
        Set<Integer> near = new HashSet<>();
        for (RestrictedArea zone : areas.findActive()) {
            if (zone.contains(position)) {
                inside.add(zone.getAreaId());
                raise(raised, AlertType.VESSEL_IN_RESTRICTED_AREA, vessel.getName() + " is inside the restricted area "
                        + zone.getName() + ".", vessel, voyage, zone);
                continue;
            }
            double distance = zone.distanceNmTo(position);
            if (distance <= approachNm) {
                near.add(zone.getAreaId());
                raise(raised, AlertType.APPROACHING_RESTRICTED_AREA, String.format(Locale.ROOT, "%s is %.1f NM from the restricted area %s.",
                        vessel.getName(), distance, zone.getName()), vessel, voyage, zone);
            }
        }
        int voyageId = voyage == null ? 0 : voyage.getVoyageId();
        alerts.autoResolve(vessel, a -> POSITION_TYPES.contains(a.getType())
                && (voyageId(a) != voyageId
                    || a.getType() == AlertType.VESSEL_IN_RESTRICTED_AREA && !inside.contains(areaId(a))
                    || a.getType() == AlertType.APPROACHING_RESTRICTED_AREA && !near.contains(areaId(a))));
        return raised;
    }

    /**
     * Tells whether a point lies inside an active restricted area.
     *
     * @param point the point
     * @return {@code true} if an active area contains the point or has it on its edge
     */
    public boolean isInsideZone(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return areas.findActive().stream().anyMatch(zone -> zone.contains(point));
    }

    /**
     * Checks all unfinished voyages, including held ones, and all vessels again after a restricted area was
     * created, changed, activated, deactivated or deleted (FR-21, FR-73).
     *
     * @param area the area that changed; it may already be deleted
     * @return the alerts that were raised
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public List<Alert> checkAreaChange(RestrictedArea area) {
        Objects.requireNonNull(area, "area");
        List<Alert> raised = new ArrayList<>();
        for (Voyage voyage : voyages.findActive()) {
            raised.addAll(checkVoyage(voyage));
        }
        for (Vessel vessel : vessels.findAll()) {
            raised.addAll(checkVessel(vessel));
        }
        return raised;
    }

    /**
     * Runs the checks that an event calls for. Problems are logged, so one failing check does not stop
     * the other listeners.
     *
     * @param fleetEvent the event; {@code VOYAGE_CHANGED}, {@code VESSEL_MOVED} and {@code ZONE_CHANGED}
     *        are handled, but not an external one (see {@link FleetEvent#isExternal()}): the window that made the
     *        change has already run the checks, and a second run would only compete with it
     */
    @Override
    public void onEvent(FleetEvent fleetEvent) {
        if (fleetEvent.isExternal()) {
            return;
        }
        try {
            if (fleetEvent.getType() == FleetEventType.VOYAGE_CHANGED && fleetEvent.getPayload() instanceof Voyage voyage) {
                checkVoyage(voyage);
                checkVessel(voyage.getVessel());
            } else if (fleetEvent.getType() == FleetEventType.VESSEL_MOVED && fleetEvent.getPayload() instanceof Vessel vessel) {
                checkVessel(vessel);
            } else if (fleetEvent.getType() == FleetEventType.ZONE_CHANGED && fleetEvent.getPayload() instanceof RestrictedArea area) {
                checkAreaChange(area);
            }
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Conflict check failed for " + fleetEvent, e);
        }
    }

    // --- shared steps --------------------------------------------------------------------------------

    private void raise(List<Alert> raised, AlertType type, String message, Vessel vessel, Voyage voyage, RestrictedArea zone) {
        Alert alert = new Alert(type, AlertSeverity.WARNING, message, vessel);
        alert.setVoyage(voyage);
        alert.setRestrictedArea(zone);
        alerts.raise(alert).ifPresent(raised::add);
    }

    /**
     * The no-route message with the recommended option and the fuel range at its end (FR-26, FR-27, FR-79).
     * The cause is shortened if needed so that the whole message fits the alert's {@value
     * AlertService#MAX_TEXT_LENGTH} characters and the recommendation is never cut off. If no recommendation
     * can be worked out, the cause alone is used.
     */
    private String withRecommendation(Voyage voyage, String cause) {
        String suffix;
        try {
            suffix = " " + recommendationText(advisor.advise(voyage));
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "No diversion recommendation for voyage " + voyage.getVoyageId(), e);
            return cause;
        }
        int max = AlertService.MAX_TEXT_LENGTH;
        if (suffix.length() >= max) {
            return suffix.trim().substring(0, Math.min(max, suffix.trim().length()));
        }
        if (cause.length() + suffix.length() <= max) {
            return cause + suffix;
        }
        return cause.substring(0, max - suffix.length() - 3) + "..." + suffix;
    }

    /** "Recommended: Doha (57.3 NM, 57.3 t). Fuel range 4900 NM." and the like, for the alert. */
    static String recommendationText(DiversionRecommendation recommendation) {
        String range = Double.isInfinite(recommendation.fuelRangeNm()) ? ""
                : String.format(Locale.ROOT, " Fuel range %.1f NM.", recommendation.fuelRangeNm());
        Optional<DiversionOption> recommended = recommendation.recommended();
        if (recommendation.situation() == DiversionRecommendation.Situation.AT_DESTINATION) {
            return "The vessel is already at its destination.";
        }
        if (recommended.isEmpty() && !recommendation.options().isEmpty()) {
            return String.format(Locale.ROOT, "No option is within the fuel range of %.1f NM. Request assistance (refuelling).",
                    recommendation.fuelRangeNm());
        }
        if (recommended.isEmpty()) {
            return (recommendation.situation() == DiversionRecommendation.Situation.EXIT_ROUTE_EXISTS
                    ? "Request an exit route (FR-68)." : "Recalculate the route (FR-30).") + range;
        }
        DiversionOption option = recommended.get();
        return switch (option.kind()) {
            case PORT -> String.format(Locale.ROOT, "Recommended: %s (%.1f NM, %.1f t)%s.", option.port().getName(),
                    option.totalNm(), option.fuel().estimateT(), option.overrideRequired() ? ", needs an override" : "") + range;
            case EXIT_AND_HOLD -> String.format(Locale.ROOT, "Recommended: exit and hold at the nearest safe point (%.1f NM).",
                    option.totalNm()) + range;
            case STAY_AT_PORT -> "Recommended: stay at " + option.port().getName() + "." + range;
            case REQUEST_EXIT_ROUTE -> "Request an exit route (FR-68)." + range;
            case PROCEED_THROUGH -> "Proceed through the restricted area (override)." + range;
            case HOLD_HERE -> recommendation.options().stream().anyMatch(o -> o.kind() == DiversionOption.Kind.PORT
                    || o.kind() == DiversionOption.Kind.EXIT_AND_HOLD || o.kind() == DiversionOption.Kind.REQUEST_EXIT_ROUTE)
                    ? String.format(Locale.ROOT, "Recommended: hold position; no option is within the fuel range of %.1f NM."
                            + " Request assistance (refuelling).", recommendation.fuelRangeNm())
                    : "Recommended: hold position." + range;
        };
    }

    /** The reason there is still no route, or empty if a route is possible now (FR-73). */
    private Optional<String> stillNoRoute(Voyage voyage) {
        try {
            if (started(voyage) || voyage.getOrigin() == null) {
                routing.calculate(voyage.getVessel(), voyage.getDestination());
            } else {
                routing.calculate(voyage.getOrigin(), voyage.getDestination());
            }
            return Optional.empty();
        } catch (NoRouteAvailableException | ValidationException e) {
            return Optional.of(e.getMessage());
        }
    }

    /** Tells whether a leg of the route, other than the exit leg, touches the area. */
    private static boolean crosses(Voyage voyage, RestrictedArea zone) {
        List<Waypoint> route = voyage.getRoute();
        for (int i = 1; i < route.size(); i++) {
            if (!route.get(i).isExitLeg() && zone.intersects(route.get(i - 1).getPoint(), route.get(i).getPoint())) {
                return true;
            }
        }
        return false;
    }

    private Voyage activeVoyage(Vessel vessel) {
        return voyages.findByVessel(vessel.getVesselId()).stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED)
                .findFirst().orElse(null);
    }

    private static boolean started(Voyage voyage) {
        return voyage.getHistory().stream().anyMatch(e -> e.getEventType() == VoyageEventType.STARTED);
    }

    private static boolean sameVoyage(Alert alert, Voyage voyage) {
        return alert.getVoyage() != null && alert.getVoyage().getVoyageId() == voyage.getVoyageId();
    }

    private static int voyageId(Alert alert) {
        return alert.getVoyage() == null ? 0 : alert.getVoyage().getVoyageId();
    }

    /** The id of the alert's area, or 0 if it has none (for example because the area was deleted). */
    private static int areaId(Alert alert) {
        return alert.getRestrictedArea() == null ? 0 : alert.getRestrictedArea().getAreaId();
    }
}
