package com.fleetops.domain.enums;

/**
 * Kind of incident reported by a vessel operator (FR-45).
 */
public enum IncidentType {

    /** Mechanical failure. */
    MECHANICAL,
    /** Medical emergency. */
    MEDICAL,
    /** Risk of collision. */
    COLLISION_RISK,
    /** Security problem. */
    SECURITY,
    /** Anything else. */
    OTHER;
}
