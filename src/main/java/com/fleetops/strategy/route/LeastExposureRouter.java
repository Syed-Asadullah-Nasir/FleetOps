package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Finds the route that sails the least distance inside active restricted areas, and among those the shortest. */
public class LeastExposureRouter {

    private static final double TIE_NM = 0.01;

    private final RouteGraphBuilder builder;
    private final RouteStrategy normal;

    /** Creates the router with the default graph builder and the visibility-graph strategy. */
    public LeastExposureRouter() {
        this(new RouteGraphBuilder(), new VisibilityGraphRouteStrategy());
    }

    /** Creates the router with a given strategy and the default graph builder. */
    public LeastExposureRouter(RouteStrategy normal) {
        this(new RouteGraphBuilder(), normal);
    }

    /** Creates the router. */
    public LeastExposureRouter(RouteGraphBuilder builder, RouteStrategy normal) {
        this.builder = Objects.requireNonNull(builder, "builder");
        this.normal = Objects.requireNonNull(normal, "normal");
    }

    /** Finds the route with the least distance inside active restricted areas, then the shortest. */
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

    private Optional<RouteResult> waterOnly(GeoPoint from, GeoPoint to, NavigableArea area) {
        try {
            return Optional.of(normal.findRoute(from, to, area, List.of()));
        } catch (NoRouteAvailableException noWater) {
            return Optional.empty();
        }
    }

    private static boolean clearlyBetter(RouteResult candidate, RouteResult current, List<RestrictedArea> zones) {
        double insideDifference = ZoneExposure.insideNm(current, zones) - ZoneExposure.insideNm(candidate, zones);
        if (Math.abs(insideDifference) > TIE_NM) {
            return insideDifference > 0;
        }
        return current.getDistanceNm() - candidate.getDistanceNm() > TIE_NM;
    }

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
                    // This way out or in leads nowhere; try the next.
                }
            }
        }
        return Optional.ofNullable(best);
    }
}
