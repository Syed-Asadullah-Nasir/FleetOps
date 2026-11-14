package com.fleetops.domain.enums;

/**
 * Status of a voyage (FR-31).
 */
public enum VoyageStatus {

    /** Created and not yet started. */
    PLANNED,
    /** Under way. */
    IN_TRANSIT,
    /** Holding position. */
    HELD,
    /** Re-routed to another port. */
    DIVERTED,
    /** Reached its destination. */
    COMPLETED,
    /** Cancelled before completion. */
    CANCELLED;
}
