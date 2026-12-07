package com.fleetops.service.fleet;

import com.fleetops.exception.ValidationException;

final class Inputs {

    private Inputs() {
    }

    static String text(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field, label + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ValidationException(field, label + " can have at most " + maxLength + " characters.");
        }
        return trimmed;
    }

    static String optionalText(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return text(value, field, label, maxLength);
    }

    static double range(double value, String field, String label, double min, double max) {
        if (Double.isNaN(value) || value < min || value > max) {
            throw new ValidationException(field, label + " must be from " + min + " to " + max + ".");
        }
        return value;
    }
}
