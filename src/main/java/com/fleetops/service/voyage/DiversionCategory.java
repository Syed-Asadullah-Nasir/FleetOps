package com.fleetops.service.voyage;

/** How a diversion option is offered to the Dispatcher when a voyage has no route (FR-27, FR-28, FR-79). */
public enum DiversionCategory {

    RECOMMENDED,

    AVAILABLE,

    NEEDS_OVERRIDE,

    HOLD
}
