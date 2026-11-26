package com.fleetops.ui.operator;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;

/**
 * How far a vessel has come along its route: the route's length, the distance still to go from the point of the
 * route nearest to the vessel, and the share already sailed. For the Operator's status card (FR-51, FR-55), as the
 * mockup's "Progress" and "Distance remaining". Display only: the route and the position come from the map
 * snapshot; nothing is stored. Pure, unit-tested.
 *
 * @param totalNm the length of the route in nautical miles
 * @param remainingNm the distance from the vessel's point on the route to its end, in nautical miles
 */
public record VoyageProgress(double totalNm, double remainingNm) {

    /**
     * Works out the progress of a vessel on a route. The vessel is placed on the nearest point of the nearest leg,
     * so a vessel slightly off the line still gets a sensible value.
     *
     * @param route the route's points, from origin to destination
     * @param position the vessel's position
     * @return the progress, or {@code null} if there is no route (fewer than two points) or no position
     */
    public static VoyageProgress of(List<GeoPoint> route, GeoPoint position) {
        if (route == null || route.size() < 2 || position == null) {
            return null;
        }
        double[] legs = new double[route.size() - 1];
        double total = 0;
        for (int i = 0; i < legs.length; i++) {
            legs[i] = route.get(i).distanceNmTo(route.get(i + 1));
            total += legs[i];
        }
        int bestLeg = 0;
        GeoPoint bestPoint = route.get(0);
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < legs.length; i++) {
            GeoPoint onLeg = nearestOnLeg(route.get(i), route.get(i + 1), position);
            double distance = onLeg.distanceNmTo(position);
            if (distance < bestDistance - 1e-9) {
                bestDistance = distance;
                bestLeg = i;
                bestPoint = onLeg;
            }
        }
        double remaining = bestPoint.distanceNmTo(route.get(bestLeg + 1));
        for (int i = bestLeg + 1; i < legs.length; i++) {
            remaining += legs[i];
        }
        return new VoyageProgress(total, Math.min(total, remaining));
    }

    /** The point of a leg nearest to a position, in a flat projection around the leg (fine for short legs). */
    private static GeoPoint nearestOnLeg(GeoPoint a, GeoPoint b, GeoPoint p) {
        double stretch = Math.cos(Math.toRadians((a.lat() + b.lat()) / 2));
        double ax = a.lng() * stretch;
        double bx = b.lng() * stretch;
        double px = p.lng() * stretch;
        double dx = bx - ax;
        double dy = b.lat() - a.lat();
        double length = dx * dx + dy * dy;
        double t = length == 0 ? 0 : ((px - ax) * dx + (p.lat() - a.lat()) * dy) / length;
        t = Math.max(0, Math.min(1, t));
        return new GeoPoint(a.lat() + t * dy, a.lng() + t * (b.lng() - a.lng()));
    }

    /**
     * Returns the share of the route already sailed, from 0 to 1.
     *
     * @return the share of the route already sailed, from 0 to 1
     */
    public double fraction() {
        return totalNm <= 0 ? 1 : Math.max(0, Math.min(1, 1 - remainingNm / totalNm));
    }
}
