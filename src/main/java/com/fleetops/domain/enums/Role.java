package com.fleetops.domain.enums;

/**
 * Role of a user account. Each account has exactly one role (FR-02, FR-03).
 */
public enum Role {

    /** Manages users, fleet data, restricted areas, settings and reports. */
    ADMINISTRATOR,
    /** Plans voyages, handles alerts and incidents, controls the simulated clock. */
    DISPATCHER,
    /** Operates one assigned vessel and reports incidents and assistance requests. */
    VESSEL_OPERATOR;
}
