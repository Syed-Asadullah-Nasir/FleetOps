package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;

/** Finds the route with the least distance inside restricted areas, then the shortest. */
public class MinExposureRouter {

    private static final double TIE_NM = 1e-6;

    private final RouteGraphBuilder builder;

    /** Creates the router with the default margin around restricted areas. */
    public MinExposureRouter() {
        this(new RouteGraphBuilder());
    }

    /** Creates the router. */
    public MinExposureRouter(RouteGraphBuilder builder) {
        this.builder = Objects.requireNonNull(builder, "builder");
    }

    private record Cost(double inside, double total) {

        int compareTo(Cost other) {
            if (Math.abs(inside - other.inside) > TIE_NM) {
                return Double.compare(inside, other.inside);
            }
            return Double.compare(total, other.total);
        }

        Cost plus(double legInside, double legTotal) {
            return new Cost(inside + legInside, total + legTotal);
        }
    }

    private record Entry(GeoPoint node, Cost cost) {
    }

    /** Finds the route with the fewest nautical miles inside active restricted areas, then the shortest. */
    public RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        RouteGeometry geometry = builder.geometry(Objects.requireNonNull(area, "area"), Objects.requireNonNull(zones, "zones"));
        if (!geometry.inWater(from) || !geometry.inWater(to)) {
            throw new NoRouteAvailableException(from.toString(), to.toString(),
                    "the start or the destination lies outside the navigable water.");
        }
        if (from.equals(to)) {
            return RouteResult.of(List.of(from), 0);
        }
        List<GeoPoint> nodes = new ArrayList<>(geometry.exposureNodes());
        for (GeoPoint end : List.of(from, to)) {
            if (!nodes.contains(end)) {
                nodes.add(end);
            }
        }
        List<GeoPoint> path = cheapestPath(geometry, nodes, from, to);
        if (path.isEmpty()) {
            throw new NoRouteAvailableException(from.toString(), to.toString(),
                    "there is no path through the navigable water, not even through restricted areas.");
        }
        return RouteResult.of(path, 0);
    }

    private static List<GeoPoint> cheapestPath(RouteGeometry geometry, List<GeoPoint> nodes, GeoPoint from, GeoPoint to) {
        Map<GeoPoint, Cost> best = new HashMap<>();
        Map<GeoPoint, GeoPoint> previous = new HashMap<>();
        Set<GeoPoint> done = new HashSet<>();
        PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> a.cost().compareTo(b.cost()));
        best.put(from, new Cost(0, 0));
        queue.add(new Entry(from, best.get(from)));
        while (!queue.isEmpty()) {
            GeoPoint node = queue.poll().node();
            if (node.equals(to)) {
                return path(previous, to);
            }
            if (!done.add(node)) {
                continue;
            }
            Cost sofar = best.get(node);
            for (GeoPoint next : nodes) {
                if (done.contains(next) || next.equals(node) || !geometry.staysInWater(node, next)) {
                    continue;
                }
                Cost cost = sofar.plus(geometry.insideNm(node, next), node.distanceNmTo(next));
                Cost known = best.get(next);
                if (known == null || cost.compareTo(known) < 0) {
                    best.put(next, cost);
                    previous.put(next, node);
                    queue.add(new Entry(next, cost));
                }
            }
        }
        return List.of();
    }

    private static List<GeoPoint> path(Map<GeoPoint, GeoPoint> previous, GeoPoint to) {
        List<GeoPoint> path = new ArrayList<>();
        for (GeoPoint at = to; at != null; at = previous.get(at)) {
            path.add(at);
        }
        Collections.reverse(path);
        return path;
    }
}
