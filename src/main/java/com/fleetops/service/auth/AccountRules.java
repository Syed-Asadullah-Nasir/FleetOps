package com.fleetops.service.auth;

import com.fleetops.exception.ValidationException;

final class AccountRules {

    private AccountRules() {
    }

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

    static void requirePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new ValidationException("password", "Please enter a password.");
        }
    }
}
