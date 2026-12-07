package com.fleetops.observer;

/** The kinds of events that services announce to the user interface (FR-43, NFR-02). */
public enum FleetEventType {

    ALERT_RAISED,

    VESSEL_MOVED,

    VOYAGE_CHANGED,

    INCIDENT_REPORTED,

    CHAT_MESSAGE,

    ZONE_CHANGED,

    PORT_CHANGED
}
