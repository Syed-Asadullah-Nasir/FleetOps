package com.fleetops.exception;

/** Base class of all FleetOps errors that are meant to reach the user (NFR-28). */
public class FleetOpsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Creates an exception with a message for the user. */
    public FleetOpsException(String message) {
        super(message);
    }

    /** Creates an exception with a message for the user and the technical cause. */
    public FleetOpsException(String message, Throwable cause) {
        super(message, cause);
    }
}
