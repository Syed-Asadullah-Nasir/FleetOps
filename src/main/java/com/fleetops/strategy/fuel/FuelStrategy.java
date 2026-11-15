package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;

/**
 * A way of estimating the fuel a vessel needs for a route (Strategy pattern, NFR-16). The fuel service
 * receives one through its constructor, so the calculation can be replaced and tested on its own
 * (NFR-15).
 */
public interface FuelStrategy {

    /**
     * Estimates the fuel needed to sail a route (FR-34), without any reserve.
     *
     * @param route the route; it must have been found
     * @param vessel the vessel that sails it
     * @return the fuel in tons, zero or more
     * @throws IllegalArgumentException if the route was not found or the burn rate or speed is not usable
     */
    double estimateFuel(RouteResult route, Vessel vessel);
}
