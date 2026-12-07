package com.fleetops.exception;

/** A save was rejected because someone else changed the record first (FR-83). */
public class ConcurrentUpdateException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final String entityName;

    /** Creates the exception. */
    public ConcurrentUpdateException(String entityName) {
        super("The " + entityName + " was changed by another user. Please reload it and try again.");
        this.entityName = entityName;
    }

    /** Creates the exception and keeps the technical cause for the log. */
    public ConcurrentUpdateException(String entityName, Throwable cause) {
        this(entityName);
        initCause(cause);
    }

    /** Returns the kind of record that was changed. */
    public String getEntityName() {
        return entityName;
    }
}
