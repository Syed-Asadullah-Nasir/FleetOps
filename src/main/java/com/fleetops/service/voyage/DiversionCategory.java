package com.fleetops.service.voyage;

/**
 * How a diversion option is offered to the Dispatcher when a voyage has no route (FR-27, FR-28, FR-79).
 */
public enum DiversionCategory {

    /** The option the system suggests; at most one per recommendation. It may still need an override. */
    RECOMMENDED,

    /** A safe option the Dispatcher may choose directly. */
    AVAILABLE,

    /**
     * A dangerous option: the port lies inside an active restricted area or beyond the fuel range. It can only
     * be chosen with a written reason, which is audited (FR-29, FR-79).
     */
    NEEDS_OVERRIDE,

    /** Holding position, either where the vessel is or at the nearest safe point (FR-27, FR-73). */
    HOLD
}
