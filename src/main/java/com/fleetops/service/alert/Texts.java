package com.fleetops.service.alert;

import com.fleetops.exception.ValidationException;

final class Texts {

    private Texts() {
    }

    static String required(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field, label + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ValidationException(field, label + " can have at most " + maxLength + " characters.");
        }
        return trimmed;
    }
}
