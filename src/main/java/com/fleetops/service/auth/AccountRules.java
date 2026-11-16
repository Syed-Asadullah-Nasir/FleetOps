package com.fleetops.service.auth;

import com.fleetops.exception.ValidationException;

/**
 * The input rules for a new account, shared by {@link UserService} and {@link AdminBootstrap} so that
 * both accept and refuse exactly the same user names and passwords (NFR-09).
 */
final class AccountRules {

    private AccountRules() {
    }

    /**
     * Checks a required text and returns it without surrounding spaces.
     *
     * @param value the text to check
     * @param field the name of the field, for the error
     * @param label how the field is called in the message, for example "A user name"
     * @param maxLength the longest allowed text
     * @return the trimmed text
     * @throws ValidationException if the text is missing or longer than {@code maxLength}
     */
    static String requireText(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field, label + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ValidationException(field, label + " can have at most " + maxLength + " characters.");
        }
        return trimmed;
    }

    /**
     * Checks a new password. The only rule is that it is not empty or blank.
     *
     * @param password the plain password
     * @throws ValidationException if the password is missing or blank
     */
    static void requirePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new ValidationException("password", "Please enter a password.");
        }
    }
}
