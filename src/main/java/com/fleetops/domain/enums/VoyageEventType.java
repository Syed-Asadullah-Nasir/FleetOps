package com.fleetops.domain.enums;

/** Kind of event in a voyage history. */
public enum VoyageEventType {

    CREATED,
    STARTED,
    HELD,
    DIVERTED,
    OVERRIDDEN,
    RECALCULATED,
    EXIT_ROUTE,
    COMPLETED,
    CANCELLED;
}
