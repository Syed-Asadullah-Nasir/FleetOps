package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A visibility graph over the navigable water (FR-25). Two nodes are neighbours when a ship can sail
 * straight from one to the other without leaving the water or touching an active restricted area.
 * Edge lengths are great-circle distances in nautical miles (NFR-25).
 *
 * <p>Built by {@link RouteGraphBuilder}. A graph is not changed after it is built; adding the start
 * and destination of a route makes a new graph.
 */
public final class RouteGraph {

    private final List<GeoPoint> nodes;
    private final Map<GeoPoint, List<GeoPoint>> adjacency;
    private final RouteGeometry geometry;

    /**
     * Creates a graph.
     *
     * @param nodes the nodes
     * @param adjacency the neighbours of each node; every edge appears in both directions
     * @param geometry the geometry the edges were checked against
     */
    RouteGraph(List<GeoPoint> nodes, Map<GeoPoint, List<GeoPoint>> adjacency, RouteGeometry geometry) {
        this.nodes = List.copyOf(nodes);
        Map<GeoPoint, List<GeoPoint>> copy = new LinkedHashMap<>();
        adjacency.forEach((node, neighbours) -> copy.put(node, List.copyOf(neighbours)));
        this.adjacency = Collections.unmodifiableMap(copy);
        this.geometry = Objects.requireNonNull(geometry, "geometry");
    }

    /**
     * Returns the nodes of the graph.
     *
     * @return an unmodifiable list of the nodes
     */
    public List<GeoPoint> getNodes() {
        return nodes;
    }

    /**
     * Returns the nodes that can be reached in a straight line from a node.
     *
     * @param node the node
     * @return an unmodifiable list of the neighbours; empty if the node is not in the graph
     */
    public List<GeoPoint> neighbors(GeoPoint node) {
        return adjacency.getOrDefault(node, List.of());
    }

    /**
     * Returns the length of the straight leg between two points.
     *
     * @param a one point
     * @param b the other point
     * @return the great-circle distance in nautical miles
     */
    public double distance(GeoPoint a, GeoPoint b) {
        return a.distanceNmTo(b);
    }

    /**
     * Returns the geometry the edges were checked against.
     *
     * @return the geometry
     */
    RouteGeometry geometry() {
        return geometry;
    }

    /**
     * Returns a new graph that also contains the given points, each joined to every node and every other
     * given point it can see. Points that are already nodes are left as they are.
     *
     * @param points the points to add, for example the start and the destination of a route
     * @return the new graph
     */
    RouteGraph withPoints(GeoPoint... points) {
        List<GeoPoint> allNodes = new ArrayList<>(nodes);
        Map<GeoPoint, List<GeoPoint>> allEdges = new LinkedHashMap<>();
        adjacency.forEach((node, neighbours) -> allEdges.put(node, new ArrayList<>(neighbours)));
        for (GeoPoint point : points) {
            if (allEdges.containsKey(point)) {
                continue;
            }
            List<GeoPoint> neighbours = new ArrayList<>();
            for (GeoPoint other : allNodes) {
                if (geometry.isClear(point, other)) {
                    neighbours.add(other);
                    allEdges.get(other).add(point);
                }
            }
            allNodes.add(point);
            allEdges.put(point, neighbours);
        }
        return new RouteGraph(allNodes, allEdges, geometry);
    }
}
