package com.fleetops.exception;

/**
 * The logged-in user's role does not allow the action (NFR-11).
 *
 * <p>The class catalog does not list this exception; it is needed so that a missing permission is
 * not reported as a failed login.
 */
public class AccessDeniedException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what is not allowed, in plain words
     */
    public AccessDeniedException(String message) {
        super(message);
    }
}
