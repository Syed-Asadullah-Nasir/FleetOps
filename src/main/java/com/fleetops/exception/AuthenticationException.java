package com.fleetops.exception;

/**
 * A login failed, or an action needs a logged-in user and nobody is logged in (FR-01, NFR-27).
 *
 * <p>The message is shown to the user, so it never says whether a user name exists.
 */
public class AuthenticationException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message why the login failed, in plain words
     */
    public AuthenticationException(String message) {
        super(message);
    }
}
