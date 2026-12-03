package com.fleetops.domain.enums;

/** The groups of records whose changes the change poller watches, one per group of tables (FR-43, NFR-02). */
public enum ChangeSource {

    ALERTS,

    INCIDENTS,

    REQUESTS,

    CHAT,

    VESSELS,

    VOYAGES,

    ZONES,

    PORTS
}
