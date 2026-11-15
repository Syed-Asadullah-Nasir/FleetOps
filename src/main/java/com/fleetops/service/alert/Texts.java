package com.fleetops.service.alert;

import com.fleetops.exception.ValidationException;

/**
 * Input check for free text shared by the incident and chat services (NFR-09).
 */
final class Texts {

    private Texts() {
    }

    /**
     * Checks a required text and returns it without surrounding spaces.
     *
     * @param value the entered text
     * @param field the field name for the exception
     * @param label how to name the field in the message, for example "The description"
     * @param maxLength the longest allowed length
     * @return the trimmed text
     * @throws ValidationException if the text is missing, blank or too long
     */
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
