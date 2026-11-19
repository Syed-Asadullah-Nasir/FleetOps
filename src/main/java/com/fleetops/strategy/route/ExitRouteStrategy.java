package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Route for a vessel that is already inside an active restricted area (FR-68, Strategy pattern NFR-16).
 *
 * <p>The route starts with an exit leg: a straight line from the vessel to the nearest point just
 * outside every active area that can be reached without leaving the navigable water. Its two waypoints
 * are marked as exit leg so the map draws it in a different colour. From there the normal route to the
 * destination follows, calculated by the next strategy. If there is no exit path, or no route from its
 * end, the result is "No route available" (FR-26, FR-27).
 *
 * <p>A vessel that is not inside an area gets the normal route without an exit leg.
 */
public class ExitRouteStrategy implements RouteStrategy {

    private final RouteGraphBuilder builder;
    private final RouteStrategy next;

    /**
     * Creates the strategy with the default graph builder, continuing with a
     * {@link VisibilityGraphRouteStrategy}.
     */
    public ExitRouteStrategy() {
        this(new RouteGraphBuilder(), new VisibilityGraphRouteStrategy());
    }

    /**
     * Creates the strategy.
     *
     * @param builder builds the geometry the exit leg is checked against
     * @param next calculates the route from the end of the exit leg to the destination
     */
    public ExitRouteStrategy(RouteGraphBuilder builder, RouteStrategy next) {
        this.builder = Objects.requireNonNull(builder, "builder");
        this.next = Objects.requireNonNull(next, "next");
    }

    /**
     * {@inheritDoc}
     *
     * <p>{@code to} may be {@code null} for a vessel without a destination; the route is then only the
     * exit leg (or just the vessel's position if it is not inside an area).
     */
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

    /**
     * Returns the point outside every active area where the vessel leaves them with the least distance inside
     * the areas, in any direction, that it can reach in a straight line without leaving the navigable water.
     * For a convex area this is the nearest point of its edge; where land lies in the way of the nearest point,
     * it is the point where a clear straight line first leaves the areas, not a point far beyond.
     *
     * @return the point, or {@code null} if there is none
     */
    private static GeoPoint nearestSafePoint(RouteGeometry geometry, GeoPoint point) {
        return geometry.bestExitPoint(point);
    }
}
