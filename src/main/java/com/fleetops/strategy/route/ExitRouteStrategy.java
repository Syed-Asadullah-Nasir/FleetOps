package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Route for a vessel that is already inside an active restricted area (FR-68, Strategy pattern NFR-16). */
public class ExitRouteStrategy implements RouteStrategy {

    private final RouteGraphBuilder builder;
    private final RouteStrategy next;

    /** Creates the strategy with the default graph builder, continuing with a VisibilityGraphRouteStrategy. */
    public ExitRouteStrategy() {
        this(new RouteGraphBuilder(), new VisibilityGraphRouteStrategy());
    }

    /** Creates the strategy. */
    public ExitRouteStrategy(RouteGraphBuilder builder, RouteStrategy next) {
        this.builder = Objects.requireNonNull(builder, "builder");
        this.next = Objects.requireNonNull(next, "next");
    }

    @Override
    public RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        Objects.requireNonNull(from, "from");
        RouteGeometry geometry = builder.geometry(area, zones);
        String destination = to == null ? "a safe position" : to.toString();
        if (!geometry.inWater(from)) {
            throw new NoRouteAvailableException(from.toString(), destination,
                    "the start point " + from + " lies outside the navigable water.");
        }
        if (!geometry.isBlocked(from)) {
            return to == null ? RouteResult.of(List.of(from), 0) : next.findRoute(from, to, area, zones);
        }
        GeoPoint safe = nearestSafePoint(geometry, from);
        if (safe == null) {
            throw new NoRouteAvailableException(from.toString(), destination,
                    "there is no way out of the restricted area " + String.join(", ", geometry.zoneNamesAt(from))
                            + " that stays in the navigable water.");
        }
        if (to == null) {
            return RouteResult.of(List.of(from, safe), 2);
        }
        List<GeoPoint> points = new ArrayList<>();
        points.add(from);
        points.addAll(next.findRoute(safe, to, area, zones).getPoints());
        return RouteResult.of(points, 2);
    }

    private static GeoPoint nearestSafePoint(RouteGeometry geometry, GeoPoint point) {
        return geometry.bestExitPoint(point);
    }
}
