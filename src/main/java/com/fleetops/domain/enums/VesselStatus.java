package com.fleetops.domain.enums;

/** Operational status of a vessel (FR-07, FR-71, FR-76). */
public enum VesselStatus {

    IDLE,
    ON_VOYAGE,
    HELD,
    UNDER_ASSISTANCE,
    RETIRED,
    POSITION_INVALID;
}
