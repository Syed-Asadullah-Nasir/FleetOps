package com.fleetops.exception;

/**
 * Input is missing or not valid, for example a required field that is empty (NFR-09).
 */
public class ValidationException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** The name of the invalid field. */
    private final String field;

    /**
     * Creates an exception for one invalid input.
     *
     * @param field the name of the invalid field, for example {@code username}
     * @param message what is wrong, in plain words
     */
    public ValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    /**
     * Returns the field that is invalid, so the user interface can mark it.
     *
     * @return the field name
     */
    public String getField() {
        return field;
    }
}
