package com.fleetops.service.voyage;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Moves a position forward along a route, for the simulated clock (FR-57). The vessel is assumed to be
 * on the route or close to it; the leg it is on is the one nearest to its position.
 *
 * <p>Within a leg the position moves on the straight line between the two waypoints in latitude and
 * longitude, like the rest of the geometry code; distances are great-circle distances in nautical miles.
 */
final class RouteProgress {

    /** Distances below this many nautical miles count as zero. */
    private static final double EPSILON_NM = 1e-9;

    private RouteProgress() {
    }

    /**
     * The result of moving along the route.
     *
     * @param position the new position
     * @param heading the direction of the last leg sailed, in degrees from north (0 to 360)
     * @param distanceNm how far the vessel actually moved
     * @param path the points sailed through, from the old to the new position
     * @param remaining the rest of the route, from the new position to the destination
     * @param arrived whether the new position is the last waypoint of the route
     */
    record Step(GeoPoint position, double heading, double distanceNm, List<GeoPoint> path, List<GeoPoint> remaining,
            boolean arrived) {
    }

    /**
     * Moves a position along a route.
     *
     * @param route the waypoints from origin to destination, at least two
     * @param from the current position
     * @param heading the current heading, kept if the vessel does not move
     * @param distanceNm how far to move, zero or more
     * @return where the vessel ends up; it stops at the destination if the distance is longer than the rest
     *         of the route
     * @throws IllegalArgumentException if the route has fewer than two points or the distance is negative
     */
    static Step advance(List<GeoPoint> route, GeoPoint from, double heading, double distanceNm) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(from, "from");
        if (route.size() < 2) {
            throw new IllegalArgumentException("A route to move along needs at least two points");
        }
        if (Double.isNaN(distanceNm) || distanceNm < 0) {
            throw new IllegalArgumentException("The distance must be zero or more but was " + distanceNm);
        }
        int leg = currentLeg(route, from);
        GeoPoint position = from;
        double left = distanceNm;
        double direction = heading;
        List<GeoPoint> path = new ArrayList<>(List.of(from));
        int next = leg + 1;
        while (next < route.size()) {
            GeoPoint target = route.get(next);
            double legLength = position.distanceNmTo(target);
            if (legLength > EPSILON_NM) {
                direction = bearing(position, target);
            }
            if (legLength <= left + EPSILON_NM) {
                left = Math.max(0, left - legLength);
                position = target;
                path.add(target);
                next++;
                if (left <= EPSILON_NM && next < route.size()) {
                    break;
                }
            } else {
                double fraction = left / legLength;
                position = new GeoPoint(position.getLat() + (target.getLat() - position.getLat()) * fraction,
                        position.getLng() + (target.getLng() - position.getLng()) * fraction);
                path.add(position);
                left = 0;
                break;
            }
        }
        boolean arrived = next >= route.size();
        List<GeoPoint> remaining = new ArrayList<>(List.of(position));
        for (int i = next; i < route.size(); i++) {
            remaining.add(route.get(i));
        }
        return new Step(position, direction, distanceNm - left, path, remaining, arrived);
    }

    /** The index of the first waypoint of the leg nearest to the position; later legs win a tie. */
    private static int currentLeg(List<GeoPoint> route, GeoPoint position) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < route.size() - 1; i++) {
            double distance = distanceToLeg(position, route.get(i), route.get(i + 1));
            if (distance <= bestDistance + EPSILON_NM) {
                best = i;
                bestDistance = Math.min(bestDistance, distance);
            }
        }
        return best;
    }

    /** Distance from a point to a leg in nautical miles, on a flat map centred on the point. */
    private static double distanceToLeg(GeoPoint p, GeoPoint a, GeoPoint b) {
        double nmPerDegreeLng = 60.0 * Math.cos(Math.toRadians(p.getLat()));
        double ax = (a.getLng() - p.getLng()) * nmPerDegreeLng;
        double ay = (a.getLat() - p.getLat()) * 60.0;
        double bx = (b.getLng() - p.getLng()) * nmPerDegreeLng;
        double by = (b.getLat() - p.getLat()) * 60.0;
        double dx = bx - ax;
        double dy = by - ay;
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / lengthSquared));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    /**
     * The initial great-circle bearing from one point to another.
     *
     * @return degrees from north, clockwise, from 0 (included) to 360 (excluded)
     */
    static double bearing(GeoPoint from, GeoPoint to) {
        double phi1 = Math.toRadians(from.getLat());
        double phi2 = Math.toRadians(to.getLat());
        double deltaLambda = Math.toRadians(to.getLng() - from.getLng());
        double y = Math.sin(deltaLambda) * Math.cos(phi2);
        double x = Math.cos(phi1) * Math.sin(phi2) - Math.sin(phi1) * Math.cos(phi2) * Math.cos(deltaLambda);
        double degrees = Math.toDegrees(Math.atan2(y, x));
        return (degrees + 360.0) % 360.0;
    }
}
