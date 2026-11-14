package com.fleetops.domain.enums;

/**
 * Operational status of a vessel (FR-07, FR-71, FR-76).
 */
public enum VesselStatus {

    /** Not on a voyage. */
    IDLE,
    /** Currently on a voyage. */
    ON_VOYAGE,
    /** Holding position. */
    HELD,
    /** Receiving assistance. */
    UNDER_ASSISTANCE,
    /** Retired; cannot be assigned to a voyage. */
    RETIRED,
    /** Imported position lies outside the navigable water; excluded from routing. */
    POSITION_INVALID;
}
