package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Waypoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The outcome of a route calculation (FR-25): the waypoints in order, the total distance in nautical
 * miles and a short message for the planner.
 *
 * <p>The first waypoint is the origin and the last is the destination. Waypoints that belong to an
 * exit leg out of a restricted area (FR-68) are marked with {@link Waypoint#isExitLeg()}; the leg
 * between two marked waypoints is drawn in the exit colour.
 *
 * <p>A result that was not found has no waypoints; its message says why. The strategies themselves
 * throw {@link com.fleetops.exception.NoRouteAvailableException} instead, so such a result is only
 * made by callers that want to keep the outcome as a value.
 */
public final class RouteResult {

    private final boolean found;
    private final List<Waypoint> waypoints;
    private final double distanceNm;
    private final String message;

    private RouteResult(boolean found, List<Waypoint> waypoints, double distanceNm, String message) {
        this.found = found;
        this.waypoints = Collections.unmodifiableList(waypoints);
        this.distanceNm = distanceNm;
        this.message = message;
    }

    /**
     * Creates a found route from points in order. The distance is the sum of the great-circle
     * distances between neighbouring points.
     *
     * @param points the points from origin to destination, at least one
     * @param exitLegPoints how many points at the start belong to the exit leg; 0 if there is none,
     *        otherwise at least 2
     * @return the route
     * @throws IllegalArgumentException if there are no points or the exit-leg count is not possible
     */
    public static RouteResult of(List<GeoPoint> points, int exitLegPoints) {
        Objects.requireNonNull(points, "points");
        if (points.isEmpty()) {
            throw new IllegalArgumentException("A route needs at least one point");
        }
        if (exitLegPoints < 0 || exitLegPoints == 1 || exitLegPoints > points.size()) {
            throw new IllegalArgumentException("Invalid number of exit-leg points: " + exitLegPoints);
        }
        List<Waypoint> waypoints = new ArrayList<>(points.size());
        double distance = 0;
        for (int i = 0; i < points.size(); i++) {
            waypoints.add(new Waypoint(i, points.get(i), i < exitLegPoints));
            if (i > 0) {
                distance += points.get(i - 1).distanceNmTo(points.get(i));
            }
        }
        String message = points.size() == 1 ? "Origin and destination are the same point."
                : String.format(Locale.ROOT,"Route found: %d waypoints, %.1f NM.", points.size(), distance);
        return new RouteResult(true, waypoints, distance, message);
    }

    /**
     * Creates a result for "No route available" (FR-26).
     *
     * @param message why there is no route, in plain words
     * @return a result that is not found and has no waypoints
     */
    public static RouteResult notFound(String message) {
        return new RouteResult(false, new ArrayList<>(), 0, Objects.requireNonNull(message, "message"));
    }

    /**
     * Tells whether a route was found.
     *
     * @return {@code true} if a route was found
     */
    public boolean isFound() {
        return found;
    }

    /**
     * Returns the waypoints from origin to destination.
     *
     * @return an unmodifiable list, empty if no route was found
     */
    public List<Waypoint> getWaypoints() {
        return waypoints;
    }

    /**
     * Returns the positions of the waypoints in order.
     *
     * @return the points, empty if no route was found
     */
    public List<GeoPoint> getPoints() {
        return waypoints.stream().map(Waypoint::getPoint).toList();
    }

    /**
     * Returns the total length of the route.
     *
     * @return the distance in nautical miles, 0 if no route was found
     */
    public double getDistanceNm() {
        return distanceNm;
    }

    /**
     * Returns a short message for the planner.
     *
     * @return the message
     */
    public String getMessage() {
        return message;
    }
}
