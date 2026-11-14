package com.fleetops.domain.enums;

/**
 * Result of route planning for a voyage (FR-25 to FR-29).
 */
public enum RouteStatus {

    /** A valid route exists. */
    ROUTED,
    /** No route is available. */
    NO_ROUTE,
    /** The dispatcher overrode a missing route with a written reason. */
    OVERRIDDEN;
}
