package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot.AlertMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.ui.dispatcher.DispatcherText;
import com.fleetops.ui.map.MapFormat;
import java.util.List;
import java.util.Objects;

/**
 * The extra lines of the Operator's status card, next to {@link OperatorStatus}: when the position was last
 * reported, the route, departure, distance, the distance still to go and the progress, the fuel check of the voyage,
 * the route check and the vessel's active alerts (FR-34, FR-37, FR-51, FR-55). Everything comes from the vessel, its
 * active voyage and the map snapshot, which the screen already has; nothing new is loaded. Pure, unit-tested.
 *
 * @param vesselStatus the vessel's status in words, for example "On voyage"
 * @param positionUpdated when the position was last changed, or "Not reported yet"
 * @param route where the voyage goes, for example "Doha → Manama", or {@value OperatorStatus#NO_VOYAGE}
 * @param departure the departure time, or "-"
 * @param distance the route's length, for example "322 NM", or "not available"
 * @param remaining the distance still to go, or "not available"
 * @param progress the share of the route sailed from 0 to 1, or -1 if not known
 * @param fuelCheck the voyage's fuel check (FR-37), or "-"
 * @param fuelShort whether the fuel check failed
 * @param routeCheck what the route status means for the operator, or "-"
 * @param routeProblem whether the route check is a problem (no route)
 * @param alerts the vessel's open and acknowledged alerts, most severe first
 */
public record OperatorDetails(String vesselStatus, String positionUpdated, String route, String departure,
        String distance, String remaining, double progress, String fuelCheck, boolean fuelShort, String routeCheck,
        boolean routeProblem, List<AlertLine> alerts) {

    /** Shown for a value that has no meaning without a voyage. */
    public static final String NONE = "-";

    /**
     * One alert of the vessel, as the operator sees it.
     *
     * @param text for example "CRITICAL · Vessel inside restricted area Hormuz Red Zone"
     * @param critical whether it is critical, shown in red
     */
    public record AlertLine(String text, boolean critical) {
        /**
         * Checks the text of the alert line.
         *
         * @throws NullPointerException if the text is {@code null}
         */
        public AlertLine {
            Objects.requireNonNull(text, "text");
        }
    }

    /** Copies the alert list. */
    public OperatorDetails {
        alerts = List.copyOf(alerts);
    }

    /**
     * Builds the extra lines.
     *
     * @param vessel the assigned vessel
     * @param voyage its active voyage, or {@code null}
     * @param mark the vessel on the map, or {@code null} while the map has not loaded
     * @param route the voyage's route on the map, or {@code null}
     * @return the lines
     */
    public static OperatorDetails of(Vessel vessel, Voyage voyage, VesselMark mark, RouteLine route) {
        String updated = vessel.getPositionUpdatedAt() == null ? "Not reported yet"
                : DispatcherText.dateTime(vessel.getPositionUpdatedAt());
        List<AlertLine> alerts = mark == null ? List.of() : mark.alerts().stream().map(OperatorDetails::line).toList();
        Voyage shown = voyage == null || DispatcherText.finished(voyage) ? null : voyage;
        if (shown == null) {
            return new OperatorDetails(MapFormat.words(vessel.getStatus()), updated, OperatorStatus.NO_VOYAGE, NONE, NONE,
                    NONE, -1, NONE, false, NONE, false, alerts);
        }
        String destination = shown.getDestination() == null ? NONE : shown.getDestination().getName();
        boolean noRoute = shown.getRouteStatus() == RouteStatus.NO_ROUTE;
        VoyageProgress progress = noRoute || route == null ? null : VoyageProgress.of(route.points(), vessel.getPosition());
        // a voyage from sea is "Current position → port": the position itself is on its own line of the card
        String origin = shown.getOrigin() != null ? shown.getOrigin().getName() : "Current position";
        return new OperatorDetails(MapFormat.words(vessel.getStatus()), updated,
                origin + " → " + destination, DispatcherText.dateTime(shown.getDepartureTime()),
                DispatcherText.distance(shown),
                progress == null ? DispatcherText.NOT_AVAILABLE : MapFormat.distance(progress.remainingNm()),
                progress == null ? -1 : progress.fraction(), DispatcherText.fuelCheck(shown),
                DispatcherText.fuelShort(shown), routeCheck(shown), noRoute, alerts);
    }

    /**
     * Says what the route status means for the operator (FR-25, FR-26, FR-29).
     *
     * @param voyage the voyage
     * @return the sentence
     */
    static String routeCheck(Voyage voyage) {
        RouteStatus status = voyage.getRouteStatus();
        if (status == RouteStatus.NO_ROUTE) {
            return "No route available. The Dispatcher decides: hold, divert or override.";
        }
        if (status == RouteStatus.OVERRIDDEN) {
            String reason = voyage.getOverrideReason();
            return "Overridden by the Dispatcher" + (reason == null || reason.isBlank() ? "." : ": " + reason);
        }
        return "Clear: the route avoids every active restricted area.";
    }

    private static AlertLine line(AlertMark alert) {
        return new AlertLine(DispatcherText.severity(alert.severity()) + " · " + alert.message(),
                alert.severity() == AlertSeverity.CRITICAL);
    }
}
