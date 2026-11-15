package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.List;

/**
 * A way of calculating a route (Strategy pattern, NFR-16). The routing service receives one through
 * its constructor, so the algorithm can be replaced and tested on its own (NFR-15).
 */
public interface RouteStrategy {

    /**
     * Calculates the shortest route that stays inside the navigable water and does not touch any
     * active restricted area (FR-25). Inactive areas in {@code zones} are ignored (FR-19).
     *
     * @param from the start
     * @param to the destination
     * @param area the navigable water
     * @param zones the restricted areas; only active ones are used
     * @return the route, never a result that is not found
     * @throws com.fleetops.exception.NoRouteAvailableException if no such route exists (FR-26, FR-69)
     */
    RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones);
}
