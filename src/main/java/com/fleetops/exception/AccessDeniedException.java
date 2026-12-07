package com.fleetops.exception;

/** The logged-in user's role does not allow the action (NFR-11). */
public class AccessDeniedException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** Creates the exception. */
    public AccessDeniedException(String message) {
        super(message);
    }
}
