package com.fleetops.domain.enums;

/**
 * Kind of record an audit log entry refers to (NFR-13).
 */
public enum AuditEntityType {

    /** A user account. */
    USER,
    /** An alert. */
    ALERT,
    /** An incident. */
    INCIDENT,
    /** An assistance request. */
    ASSISTANCE_REQUEST,
    /** A voyage. */
    VOYAGE,
    /** A restricted area. */
    RESTRICTED_AREA,
    /** A settings snapshot; entries for a restore from a file use the id 0. */
    SETTINGS_SNAPSHOT,
    /** A port edited by the Administrator (approved extension "Edit ports", migration M004). */
    PORT;
}
