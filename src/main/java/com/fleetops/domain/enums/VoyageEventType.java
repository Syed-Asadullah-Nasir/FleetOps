package com.fleetops.domain.enums;

/**
 * Kind of event in a voyage history.
 */
public enum VoyageEventType {

    /** Voyage created. */
    CREATED,
    /** Voyage started. */
    STARTED,
    /** Voyage put on hold. */
    HELD,
    /** Voyage diverted. */
    DIVERTED,
    /** Missing route overridden. */
    OVERRIDDEN,
    /** Route recalculated. */
    RECALCULATED,
    /** Exit route from a restricted area requested. */
    EXIT_ROUTE,
    /** Voyage completed. */
    COMPLETED,
    /** Voyage cancelled. */
    CANCELLED;
}
