package com.fleetops.exception;

/** A login failed, or an action needs a logged-in user and nobody is logged in (FR-01, NFR-27). */
public class AuthenticationException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** Creates the exception. */
    public AuthenticationException(String message) {
        super(message);
    }
}
