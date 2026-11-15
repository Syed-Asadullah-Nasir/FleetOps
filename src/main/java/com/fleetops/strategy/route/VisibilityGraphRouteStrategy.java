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

/**
 * Finds the shortest route with A* search on a visibility graph (FR-25, Strategy pattern NFR-16).
 *
 * <p>The graph holds the corners of the navigable water and of a thin margin around the active
 * restricted areas; the start and destination are added and joined to every node they can see. The
 * heuristic is the great-circle distance to the destination, which never overestimates, so the result
 * is the shortest route in the graph. No route is drawn through a restricted area (FR-26).
 *
 * <p>A start or destination outside the navigable water, or inside an active restricted area, gives
 * "No route available" that says which point lies in which area (FR-69). A vessel already inside an
 * area needs {@link ExitRouteStrategy} instead.
 */
public class VisibilityGraphRouteStrategy implements RouteStrategy {

    private final RouteGraphBuilder builder;

    /**
     * Creates the strategy with the default graph builder.
     */
    public VisibilityGraphRouteStrategy() {
        this(new RouteGraphBuilder());
    }

    /**
     * Creates the strategy with a given graph builder.
     *
     * @param builder builds the graph for each route
     */
    public VisibilityGraphRouteStrategy(RouteGraphBuilder builder) {
        this.builder = Objects.requireNonNull(builder, "builder");
    }

    /**
     * {@inheritDoc}
     *
     * <p>If the start and destination are the same point, the route is that single point with a
     * distance of 0.
     */
    @Override
    public RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        RouteGraph graph = builder.build(area, zones);
        RouteGeometry geometry = graph.geometry();
        checkEndpoint(geometry, from, "start", from, to);
        checkEndpoint(geometry, to, "destination", from, to);
        if (from.equals(to)) {
            return RouteResult.of(List.of(from), 0);
        }
        List<GeoPoint> path = shortestPath(graph.withPoints(from, to), from, to);
        if (path.isEmpty()) {
            throw new NoRouteAvailableException(from.toString(), to.toString(),
                    "active restricted areas block every path through the navigable water.");
        }
        return RouteResult.of(path, 0);
    }

    private static void checkEndpoint(RouteGeometry geometry, GeoPoint point, String role, GeoPoint from, GeoPoint to) {
        if (!geometry.inWater(point)) {
            throw new NoRouteAvailableException(from.toString(), to.toString(),
                    "the " + role + " point " + point + " lies outside the navigable water.");
        }
        if (geometry.isBlocked(point)) {
            List<String> names = geometry.zoneNamesAt(point);
            String where = names.isEmpty() ? "on the edge of an active restricted area"
                    : "inside the restricted area " + String.join(", ", names);
            throw new NoRouteAvailableException(from.toString(), to.toString(),
                    "the " + role + " point " + point + " lies " + where + ".");
        }
    }

    /** A node waiting in the A* queue with its estimated total length. */
    private record Entry(GeoPoint node, double estimate) {
    }

    /**
     * A* search from {@code from} to {@code to}.
     *
     * @return the points of the shortest path, or an empty list if {@code to} cannot be reached
     */
    private List<GeoPoint> shortestPath(RouteGraph graph, GeoPoint from, GeoPoint to) {
        Map<GeoPoint, Double> best = new HashMap<>();
        Map<GeoPoint, GeoPoint> previous = new HashMap<>();
        Set<GeoPoint> done = new HashSet<>();
        PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> Double.compare(a.estimate(), b.estimate()));
        best.put(from, 0.0);
        queue.add(new Entry(from, graph.distance(from, to)));
        while (!queue.isEmpty()) {
            GeoPoint node = queue.poll().node();
            if (node.equals(to)) {
                return path(previous, to);
            }
            if (!done.add(node)) {
                continue;
            }
            double sofar = best.get(node);
            for (GeoPoint next : graph.neighbors(node)) {
                double length = sofar + graph.distance(node, next);
                if (!done.contains(next) && length < best.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                    best.put(next, length);
                    previous.put(next, node);
                    queue.add(new Entry(next, length + graph.distance(next, to)));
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
