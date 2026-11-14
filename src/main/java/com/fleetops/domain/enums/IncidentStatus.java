package com.fleetops.domain.enums;

/**
 * Status of an incident or assistance request (FR-48).
 */
public enum IncidentStatus {

    /** Reported and not yet handled. */
    OPEN,
    /** Seen by a dispatcher. */
    ACKNOWLEDGED,
    /** Being handled. */
    IN_PROGRESS,
    /** Closed. */
    RESOLVED;
}
