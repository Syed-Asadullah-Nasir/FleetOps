package com.fleetops.domain.enums;

/**
 * Kind of alert (FR-38).
 */
public enum AlertType {

    /** The planned route conflicts with a restricted area. */
    RESTRICTED_AREA_CONFLICT,
    /** Fuel is not sufficient. */
    LOW_FUEL,
    /** A vessel is inside an active restricted area. */
    VESSEL_IN_RESTRICTED_AREA,
    /** No route is available. */
    NO_ROUTE,
    /** A new incident was reported. */
    INCIDENT,
    /** A new assistance request was made. */
    HELP_REQUEST,
    /** A vessel is approaching a restricted area. */
    APPROACHING_RESTRICTED_AREA,
    /** An assistance request stayed unanswered. */
    HELP_REQUEST_REMINDER;
}
