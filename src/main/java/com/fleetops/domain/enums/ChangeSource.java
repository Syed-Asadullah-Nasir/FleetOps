package com.fleetops.domain.enums;

/**
 * The groups of records whose changes the change poller watches, one per group of tables (FR-43, NFR-02).
 * Each group stands for the {@code FleetEventType} that the screens already listen to.
 */
public enum ChangeSource {

    /** The alerts: a new one, or one acknowledged or resolved. */
    ALERTS,

    /** The incidents reported by operators and answered by Dispatchers. */
    INCIDENTS,

    /** The help requests and the Dispatchers' answers to them. */
    REQUESTS,

    /** The chat messages between Dispatchers and operators. */
    CHAT,

    /** The vessels: position, speed, fuel and status. */
    VESSELS,

    /** The voyages: status, route and fuel check. */
    VOYAGES,

    /** The restricted areas: shape, details and whether they are active. */
    ZONES,

    /** The ports: name, country, position and whether they are active. */
    PORTS
}
