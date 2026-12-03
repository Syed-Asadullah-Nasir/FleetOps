package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.List;

/** A way of calculating a route (Strategy pattern, NFR-16). */
public interface RouteStrategy {

    /** Calculates the shortest route in navigable water that avoids restricted areas (FR-25). */
    RouteResult findRoute(GeoPoint from, GeoPoint to, NavigableArea area, List<RestrictedArea> zones);
}
