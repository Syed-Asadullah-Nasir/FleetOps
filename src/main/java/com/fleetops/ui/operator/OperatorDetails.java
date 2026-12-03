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

/** Extra lines of the operator's status card (FR-34, FR-37, FR-51, FR-55). */
public record OperatorDetails(String vesselStatus, String positionUpdated, String route, String departure,
        String distance, String remaining, double progress, String fuelCheck, boolean fuelShort, String routeCheck,
        boolean routeProblem, List<AlertLine> alerts) {

    public static final String NONE = "-";

    /** One alert of the vessel, as the operator sees it. */
    public record AlertLine(String text, boolean critical) {
        /** Checks the text of the alert line. */
        public AlertLine {
            Objects.requireNonNull(text, "text");
        }
    }

    /** Copies the alert list. */
    public OperatorDetails {
        alerts = List.copyOf(alerts);
    }

    /** Builds the extra lines. */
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
        String origin = shown.getOrigin() != null ? shown.getOrigin().getName() : "Current position";
        return new OperatorDetails(MapFormat.words(vessel.getStatus()), updated,
                origin + " → " + destination, DispatcherText.dateTime(shown.getDepartureTime()),
                DispatcherText.distance(shown),
                progress == null ? DispatcherText.NOT_AVAILABLE : MapFormat.distance(progress.remainingNm()),
                progress == null ? -1 : progress.fraction(), DispatcherText.fuelCheck(shown),
                DispatcherText.fuelShort(shown), routeCheck(shown), noRoute, alerts);
    }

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
