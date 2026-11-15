package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Builds the visibility graph a route is searched in (FR-25).
 *
 * <p>The nodes are the corners of the navigable water (the inward-pointing ones are where a shortest
 * route bends around the coast) and the corners of a thin margin around the active restricted areas.
 * Two nodes are joined when the straight line between them stays in the water and does not touch any
 * active restricted area. Overlapping areas count as one blocked region and parts of an area outside the
 * water are ignored (FR-72); inactive areas are ignored completely (FR-19).
 */
public class RouteGraphBuilder {

    /**
     * Default width of the margin kept around restricted areas: 0.005 degrees, about 0.3 nautical miles.
     * It is small enough that the narrowest channel of the TA's Strait of Hormuz (about 1.3 NM) stays
     * open while no area is active there.
     */
    public static final double DEFAULT_ZONE_MARGIN_DEG = 0.005;

    private final double zoneMarginDeg;

    /**
     * Creates a builder with the default margin around restricted areas.
     */
    public RouteGraphBuilder() {
        this(DEFAULT_ZONE_MARGIN_DEG);
    }

    /**
     * Creates a builder with a given margin around restricted areas.
     *
     * @param zoneMarginDeg the width of the margin in degrees, greater than 0
     * @throws IllegalArgumentException if the margin is not greater than 0
     */
    public RouteGraphBuilder(double zoneMarginDeg) {
        if (!(zoneMarginDeg > 0)) {
            throw new IllegalArgumentException("The margin must be greater than 0 but was " + zoneMarginDeg);
        }
        this.zoneMarginDeg = zoneMarginDeg;
    }

    /**
     * Builds the visibility graph for the navigable water and the active restricted areas.
     *
     * @param area the navigable water
     * @param zones the restricted areas; only active ones are used
     * @return the graph
     * @throws NullPointerException if an argument is {@code null}
     */
    public RouteGraph build(NavigableArea area, List<RestrictedArea> zones) {
        RouteGeometry geometry = geometry(area, zones);
        List<GeoPoint> nodes = geometry.nodes();
        Map<GeoPoint, List<GeoPoint>> adjacency = new LinkedHashMap<>();
        for (GeoPoint node : nodes) {
            adjacency.put(node, new ArrayList<>());
        }
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                GeoPoint a = nodes.get(i);
                GeoPoint b = nodes.get(j);
                if (geometry.isClear(a, b)) {
                    adjacency.get(a).add(b);
                    adjacency.get(b).add(a);
                }
            }
        }
        return new RouteGraph(nodes, adjacency, geometry);
    }

    /**
     * Builds only the geometry, without the graph; enough for checking points and single legs.
     *
     * @param area the navigable water
     * @param zones the restricted areas; only active ones are used
     * @return the geometry
     */
    RouteGeometry geometry(NavigableArea area, List<RestrictedArea> zones) {
        return new RouteGeometry(Objects.requireNonNull(area, "area"), Objects.requireNonNull(zones, "zones"), zoneMarginDeg);
    }
}
