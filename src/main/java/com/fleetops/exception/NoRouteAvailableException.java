package com.fleetops.exception;

/** No route stays in navigable water and avoids every active restricted area (FR-26, FR-69). */
public class NoRouteAvailableException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    private final String origin;
    private final String destination;
    private final String reason;

    /** Creates the exception. */
    public NoRouteAvailableException(String origin, String destination, String reason) {
        super("No route available from " + origin + " to " + destination + ": " + reason);
        this.origin = origin;
        this.destination = destination;
        this.reason = reason;
    }

    /** Returns why there is no route, without the origin and destination. */
    public String getReason() {
        return reason;
    }

    /** Returns the start of the requested route. */
    public String getOrigin() {
        return origin;
    }

    /** Returns the end of the requested route. */
    public String getDestination() {
        return destination;
    }
}
