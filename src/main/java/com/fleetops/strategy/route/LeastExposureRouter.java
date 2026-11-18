package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Finds the route that sails the least distance inside active restricted areas, and among those the
 * shortest. It is used for diversion options when the start or the destination lies inside an area, where
 * a route that never touches an area does not exist.
 *
 * <p>Two routes are compared and the better one is returned:
 * <ol>
 *   <li>Composed: an exit leg from the start to the nearest safe point (FR-68), the normal route that
 *       touches no area, and an entry leg from the safe point nearest the destination into it. A start or
 *       destination outside every area needs no such leg. The exit leg is marked on the waypoints.</li>
 *   <li>Water only: the shortest route inside the navigable water that ignores the areas. It wins for
 *       example when the destination lies close by in the same area, or when no safe water exists.</li>
 * </ol>
 * "Better" means fewer nautical miles inside active areas ({@link ZoneExposure}), then a shorter total;
 * on a tie (within 0.01 NM) the composed route is kept, so its exit leg stays marked.
 *
 * <p>This class does not implement {@link RouteStrategy} on purpose: a strategy promises routes that never
 * touch an active area, and the routes found here may cross one.
 */
public class LeastExposureRouter {

    /** Two distances closer than this, in nautical miles, count as equal. */
    private static final double TIE_NM = 0.01;

    private final RouteStrategy normal;
    private final RouteStrategy exit;

    /**
     * Creates the router with the visibility-graph strategy and the exit-route strategy.
     */
    public LeastExposureRouter() {
        this(new VisibilityGraphRouteStrategy(), new ExitRouteStrategy());
    }

    /**
     * Creates the router with given strategies.
     *
     * @param normal calculates routes that touch no active area
     * @param exit calculates exit legs; it must accept a {@code null} destination and then return only the
     *        exit leg, or just the start if it lies outside every area, like {@link ExitRouteStrategy}
     */
    public LeastExposureRouter(RouteStrategy normal, RouteStrategy exit) {
        this.normal = Objects.requireNonNull(normal, "normal");
        this.exit = Objects.requireNonNull(exit, "exit");
    }

    /**
     * Finds the route with the least distance inside active restricted areas, then the shortest.
     *
     * @param from the start; it may lie inside an active area
     * @param to the destination; it may lie inside an active area
     * @param area the navigable water
     * @param zones the restricted areas; only active ones are used
     * @return the route; if the start lies inside an area and the route begins with its exit leg, that leg
     *         is marked
     * @throws NoRouteAvailableException if not even the navigable water alone connects the two points
     * @throws NullPointerException if an argument is {@code null}
     */
    public RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(zones, "zones");
        Optional<RouteResult> composed = composed(from, to, area, zones);
        Optional<RouteResult> waterOnly = waterOnly(from, to, area);
        if (composed.isPresent() && waterOnly.isPresent()) {
            return better(waterOnly.get(), composed.get(), zones) ? waterOnly.get() : composed.get();
        }
        return composed.or(() -> waterOnly).orElseThrow(() -> new NoRouteAvailableException(from.toString(), to.toString(),
                "there is no path through the navigable water, not even through restricted areas."));
    }

    /** The shortest route inside the navigable water that ignores the areas, or empty if there is none. */
    private Optional<RouteResult> waterOnly(GeoPoint from, GeoPoint to, NavigableArea area) {
        try {
            return Optional.of(normal.findRoute(from, to, area, List.of()));
        } catch (NoRouteAvailableException noWater) {
            return Optional.empty();
        }
    }

    /**
     * Tells whether the water-only route is clearly better than the composed one. On a tie the composed
     * route is kept, because its exit leg is marked for the map and the conflict check (FR-68).
     */
    private static boolean better(RouteResult waterOnly, RouteResult composed, List<RestrictedArea> zones) {
        double insideDifference = ZoneExposure.insideNm(composed, zones) - ZoneExposure.insideNm(waterOnly, zones);
        if (Math.abs(insideDifference) > TIE_NM) {
            return insideDifference > 0;
        }
        return composed.getDistanceNm() - waterOnly.getDistanceNm() > TIE_NM;
    }

    /** Exit leg, normal route and entry leg, or empty if one of them does not exist. */
    private Optional<RouteResult> composed(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        try {
            List<GeoPoint> out = exit.findRoute(from, null, area, zones).getPoints();
            List<GeoPoint> in = new ArrayList<>(exit.findRoute(to, null, area, zones).getPoints());
            Collections.reverse(in);
            List<GeoPoint> middle = normal.findRoute(out.get(out.size() - 1), in.get(0), area, zones).getPoints();
            List<GeoPoint> points = new ArrayList<>(out);
            points.addAll(middle.subList(1, middle.size()));
            points.addAll(in.subList(1, in.size()));
            return Optional.of(RouteResult.of(points, out.size() > 1 ? out.size() : 0));
        } catch (NoRouteAvailableException none) {
            return Optional.empty();
        }
    }
}
