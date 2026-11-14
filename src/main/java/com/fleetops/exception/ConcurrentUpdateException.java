package com.fleetops.exception;

/**
 * Two users changed the same record at the same time; the second save is rejected and the user is
 * asked to reload the record (FR-83, optimistic locking).
 */
public class ConcurrentUpdateException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** The kind of record that was changed. */
    private final String entityName;

    /**
     * Creates the exception.
     *
     * @param entityName the kind of record, for example {@code Voyage}
     */
    public ConcurrentUpdateException(String entityName) {
        super("The " + entityName + " was changed by another user. Please reload it and try again.");
        this.entityName = entityName;
    }

    /**
     * Creates the exception and keeps the technical cause for the log.
     *
     * @param entityName the kind of record, for example {@code Voyage}
     * @param cause the technical cause
     */
    public ConcurrentUpdateException(String entityName, Throwable cause) {
        this(entityName);
        initCause(cause);
    }

    /**
     * Returns the kind of record that was changed.
     *
     * @return the entity name
     */
    public String getEntityName() {
        return entityName;
    }
}
