package com.fleetops.domain.enums;

/** Kind of record an audit log entry refers to (NFR-13). */
public enum AuditEntityType {

    USER,
    ALERT,
    INCIDENT,
    ASSISTANCE_REQUEST,
    VOYAGE,
    RESTRICTED_AREA,
    SETTINGS_SNAPSHOT,
    PORT;
}
