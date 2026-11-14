package com.fleetops.domain.enums;

/**
 * Status of an alert (FR-39).
 */
public enum AlertStatus {

    /** Raised and not yet handled. */
    OPEN,
    /** Seen by a dispatcher. */
    ACKNOWLEDGED,
    /** Handled or no longer applicable. */
    RESOLVED;
}
