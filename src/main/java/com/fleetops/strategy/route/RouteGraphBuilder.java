package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Builds the visibility graph a route is searched in (FR-25). */
public class RouteGraphBuilder {

    public static final double DEFAULT_ZONE_MARGIN_DEG = 0.005;

    private final double zoneMarginDeg;

    /** Creates a builder with the default margin around restricted areas. */
    public RouteGraphBuilder() {
        this(DEFAULT_ZONE_MARGIN_DEG);
    }

    /** Creates a builder with a given margin around restricted areas. */
    public RouteGraphBuilder(double zoneMarginDeg) {
        if (!(zoneMarginDeg > 0)) {
            throw new IllegalArgumentException("The margin must be greater than 0 but was " + zoneMarginDeg);
        }
        this.zoneMarginDeg = zoneMarginDeg;
    }

    /** Builds the visibility graph for the navigable water and the active restricted areas. */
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

    RouteGeometry geometry(NavigableArea area, List<RestrictedArea> zones) {
        return new RouteGeometry(Objects.requireNonNull(area, "area"), Objects.requireNonNull(zones, "zones"), zoneMarginDeg);
    }
}
