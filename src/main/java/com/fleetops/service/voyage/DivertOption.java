package com.fleetops.service.voyage;

import com.fleetops.domain.model.Port;
import com.fleetops.strategy.route.RouteResult;

/** A port a voyage can be diverted to, with route and fuel check (FR-28, FR-79). */
public record DivertOption(Port port, RouteResult route, FuelCheck fuel) {

    /** Tells whether the port can be chosen directly. */
    public boolean selectableWithoutOverride() {
        return fuel.isSufficient();
    }
}
