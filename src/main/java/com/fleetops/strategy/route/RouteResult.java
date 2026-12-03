package com.fleetops.strategy.route;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Waypoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Outcome of a route calculation: waypoints, distance and message (FR-25). */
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

    /** Creates a found route from points in order. */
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

    /** Creates a result for "No route available" (FR-26). */
    public static RouteResult notFound(String message) {
        return new RouteResult(false, new ArrayList<>(), 0, Objects.requireNonNull(message, "message"));
    }

    /** Tells whether a route was found. */
    public boolean isFound() {
        return found;
    }

    /** Returns the waypoints from origin to destination. */
    public List<Waypoint> getWaypoints() {
        return waypoints;
    }

    /** Returns the positions of the waypoints in order. */
    public List<GeoPoint> getPoints() {
        return waypoints.stream().map(Waypoint::getPoint).toList();
    }

    /** Returns the total length of the route. */
    public double getDistanceNm() {
        return distanceNm;
    }

    /** Returns a short message for the planner. */
    public String getMessage() {
        return message;
    }
}
