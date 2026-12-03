package com.fleetops.exception;

/** Input is missing or not valid, for example a required field that is empty (NFR-09). */
public class ValidationException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final String field;

    /** Creates an exception for one invalid input. */
    public ValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    /** Returns the field that is invalid, so the user interface can mark it. */
    public String getField() {
        return field;
    }
}
