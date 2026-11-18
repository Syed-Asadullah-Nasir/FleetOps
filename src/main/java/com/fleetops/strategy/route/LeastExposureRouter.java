package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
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
 *   <li>Composed: an exit leg from the start to a safe point just outside the area (FR-68), the normal
 *       route that touches no area, and an entry leg from a safe point into the destination's area. Every
 *       side of the area is tried (for a zone across a strait, both ends), so the route can leave towards
 *       the side its destination lies on. A start or destination outside every area needs no such leg. The
 *       exit leg is marked on the waypoints.</li>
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

    private final RouteGraphBuilder builder;
    private final RouteStrategy normal;

    /**
     * Creates the router with the default graph builder and the visibility-graph strategy.
     */
    public LeastExposureRouter() {
        this(new RouteGraphBuilder(), new VisibilityGraphRouteStrategy());
    }

    /**
     * Creates the router with a given strategy and the default graph builder.
     *
     * @param normal calculates routes that touch no active area
     */
    public LeastExposureRouter(RouteStrategy normal) {
        this(new RouteGraphBuilder(), normal);
    }

    /**
     * Creates the router.
     *
     * @param builder builds the geometry the exit and entry legs are checked against
     * @param normal calculates routes that touch no active area
     */
    public LeastExposureRouter(RouteGraphBuilder builder, RouteStrategy normal) {
        this.builder = Objects.requireNonNull(builder, "builder");
        this.normal = Objects.requireNonNull(normal, "normal");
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
            return clearlyBetter(waterOnly.get(), composed.get(), zones) ? waterOnly.get() : composed.get();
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
     * Tells whether a candidate is clearly better than the current choice: fewer NM inside the areas, or as
     * many and a shorter total. On a tie the current choice is kept; the composed route is the current choice
     * against the water-only one, because its exit leg is marked for the map and the conflict check (FR-68).
     */
    private static boolean clearlyBetter(RouteResult candidate, RouteResult current, List<RestrictedArea> zones) {
        double insideDifference = ZoneExposure.insideNm(current, zones) - ZoneExposure.insideNm(candidate, zones);
        if (Math.abs(insideDifference) > TIE_NM) {
            return insideDifference > 0;
        }
        return current.getDistanceNm() - candidate.getDistanceNm() > TIE_NM;
    }

    /**
     * The best composed route: an exit leg to one of the ways out of the blocked region (one per side, see
     * {@link RouteGeometry#exitPoints}), the normal route, and an entry leg from one of the ways into the
     * destination's area. Empty if no combination connects.
     */
    private Optional<RouteResult> composed(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        RouteGeometry geometry = builder.geometry(area, zones);
        if (!geometry.inWater(from) || !geometry.inWater(to)) {
            return Optional.empty();
        }
        List<GeoPoint> ways = geometry.isBlocked(from) ? geometry.exitPoints(from) : List.of(from);
        List<GeoPoint> entries = geometry.isBlocked(to) ? geometry.exitPoints(to) : List.of(to);
        RouteResult best = null;
        for (GeoPoint out : ways) {
            for (GeoPoint in : entries) {
                try {
                    List<GeoPoint> points = new ArrayList<>();
                    if (!out.equals(from)) {
                        points.add(from);
                    }
                    points.addAll(normal.findRoute(out, in, area, zones).getPoints());
                    if (!in.equals(to)) {
                        points.add(to);
                    }
                    RouteResult route = RouteResult.of(points, out.equals(from) ? 0 : 2);
                    if (best == null || clearlyBetter(route, best, zones)) {
                        best = route;
                    }
                } catch (NoRouteAvailableException none) {
                    // this way out or in leads nowhere; try the next
                }
            }
        }
        return Optional.ofNullable(best);
    }
}
