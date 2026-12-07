package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;

/** A way of estimating the fuel a vessel needs for a route (Strategy pattern, NFR-16). */
public interface FuelStrategy {

    /** Estimates the fuel needed to sail a route (FR-34), without any reserve. */
    double estimateFuel(RouteResult route, Vessel vessel);
}
