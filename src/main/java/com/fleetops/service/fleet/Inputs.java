package com.fleetops.service.fleet;

import com.fleetops.exception.ValidationException;

/**
 * Small input checks shared by the fleet services (NFR-09).
 */
final class Inputs {

    private Inputs() {
    }

    /**
     * Checks a required text field and returns it without surrounding spaces.
     *
     * @param value the entered text
     * @param field the field name for the exception
     * @param label how to name the field in the message, for example "A port name"
     * @param maxLength the longest allowed length
     * @return the trimmed text
     * @throws ValidationException if the text is missing, blank or too long
     */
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

    /**
     * Checks an optional text field.
     *
     * @param value the entered text, possibly {@code null} or blank
     * @param field the field name for the exception
     * @param label how to name the field in the message
     * @param maxLength the longest allowed length
     * @return the trimmed text, or {@code null} if nothing was entered
     * @throws ValidationException if the text is too long
     */
    static String optionalText(String value, String field, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return text(value, field, label, maxLength);
    }

    /**
     * Checks that a number lies in a range.
     *
     * @param value the number
     * @param field the field name for the exception
     * @param label how to name the field in the message, for example "The speed"
     * @param min the smallest allowed value
     * @param max the largest allowed value
     * @return the same number
     * @throws ValidationException if the number is not a number or outside the range
     */
    static double range(double value, String field, String label, double min, double max) {
        if (Double.isNaN(value) || value < min || value > max) {
            throw new ValidationException(field, label + " must be from " + min + " to " + max + ".");
        }
        return value;
    }
}
