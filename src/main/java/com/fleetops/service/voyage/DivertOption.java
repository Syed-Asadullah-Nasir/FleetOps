package com.fleetops.service.voyage;

import com.fleetops.domain.model.Port;
import com.fleetops.strategy.route.RouteResult;

/**
 * A port a voyage can be diverted to (FR-28): the port, the route to it without crossing an active
 * restricted area, and the fuel check for that route (FR-79).
 *
 * @param port the port
 * @param route the route from the vessel's position (or the planned origin) to the port
 * @param fuel the fuel check for that route
 */
public record DivertOption(Port port, RouteResult route, FuelCheck fuel) {

    /**
     * Tells whether the port can be chosen directly. A port that the fuel on board plus the reserve
     * cannot reach may only be chosen through an override (FR-79).
     *
     * @return {@code true} if the fuel is sufficient
     */
    public boolean selectableWithoutOverride() {
        return fuel.isSufficient();
    }
}
