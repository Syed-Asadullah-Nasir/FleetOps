package com.fleetops.exception;

/**
 * No route exists between two points that stays inside the navigable water and avoids every active
 * restricted area (FR-26, FR-69). This is an expected result, for example when a restricted area
 * blocks a strait; the planner then shows "No route available" and offers hold, divert or override
 * (FR-27).
 */
public class NoRouteAvailableException extends FleetOpsException {

    private static final long serialVersionUID = 1L;

    /** The start of the requested route, as shown to the user. */
    private final String origin;

    /** The end of the requested route, as shown to the user. */
    private final String destination;

    /** Why there is no route, in plain words. */
    private final String reason;

    /**
     * Creates the exception.
     *
     * @param origin the start of the requested route, for example a port name or {@code [26.0, 56.0]}
     * @param destination the end of the requested route
     * @param reason why there is no route, in plain words, for example which point lies in which area
     */
    public NoRouteAvailableException(String origin, String destination, String reason) {
        super("No route available from " + origin + " to " + destination + ": " + reason);
        this.origin = origin;
        this.destination = destination;
        this.reason = reason;
    }

    /**
     * Returns why there is no route, without the origin and destination.
     *
     * @return the reason in plain words
     */
    public String getReason() {
        return reason;
    }

    /**
     * Returns the start of the requested route.
     *
     * @return the origin as shown to the user
     */
    public String getOrigin() {
        return origin;
    }

    /**
     * Returns the end of the requested route.
     *
     * @return the destination as shown to the user
     */
    public String getDestination() {
        return destination;
    }
}
