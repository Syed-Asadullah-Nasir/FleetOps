package com.fleetops.exception;

/**
 * Base class of all FleetOps errors that are meant to reach the user (NFR-28).
 *
 * <p>It is unchecked, so repositories and services do not have to declare it. The message is
 * written for the user in plain words; the technical cause, if any, is kept for the log.
 */
public class FleetOpsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception with a message for the user.
     *
     * @param message what went wrong, in plain words
     */
    public FleetOpsException(String message) {
        super(message);
    }

    /**
     * Creates an exception with a message for the user and the technical cause.
     *
     * @param message what went wrong, in plain words
     * @param cause the technical cause, written to the log only
     */
    public FleetOpsException(String message, Throwable cause) {
        super(message, cause);
    }
}
