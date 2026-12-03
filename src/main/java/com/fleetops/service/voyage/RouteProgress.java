package com.fleetops.service.voyage;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class RouteProgress {

    private static final double EPSILON_NM = 1e-9;

    private RouteProgress() {
    }

    record Step(GeoPoint position, double heading, double distanceNm, List<GeoPoint> path, List<GeoPoint> remaining,
            boolean arrived) {
    }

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
