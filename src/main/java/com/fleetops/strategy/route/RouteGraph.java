package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A visibility graph over the navigable water (FR-25). */
public final class RouteGraph {

    private final List<GeoPoint> nodes;
    private final Map<GeoPoint, List<GeoPoint>> adjacency;
    private final RouteGeometry geometry;

    RouteGraph(List<GeoPoint> nodes, Map<GeoPoint, List<GeoPoint>> adjacency, RouteGeometry geometry) {
        this.nodes = List.copyOf(nodes);
        Map<GeoPoint, List<GeoPoint>> copy = new LinkedHashMap<>();
        adjacency.forEach((node, neighbours) -> copy.put(node, List.copyOf(neighbours)));
        this.adjacency = Collections.unmodifiableMap(copy);
        this.geometry = Objects.requireNonNull(geometry, "geometry");
    }

    /** Returns the nodes of the graph. */
    public List<GeoPoint> getNodes() {
        return nodes;
    }

    /** Returns the nodes that can be reached in a straight line from a node. */
    public List<GeoPoint> neighbors(GeoPoint node) {
        return adjacency.getOrDefault(node, List.of());
    }

    /** Returns the length of the straight leg between two points. */
    public double distance(GeoPoint a, GeoPoint b) {
        return a.distanceNmTo(b);
    }

    RouteGeometry geometry() {
        return geometry;
    }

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
