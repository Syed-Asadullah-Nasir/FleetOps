package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.PolygonValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Shape of a restricted area while it is edited with the mouse (FR-18). */
public record ZoneEditModel(List<GeoPoint> corners) {

    public static final int MIN_CORNERS = 3;

    /** Checks the corners and keeps a copy of them. */
    public ZoneEditModel {
        corners = List.copyOf(Objects.requireNonNull(corners, "corners"));
    }

    /** Moves one corner. */
    public ZoneEditModel moveCorner(int index, GeoPoint to) {
        List<GeoPoint> next = new ArrayList<>(corners);
        next.set(index, Objects.requireNonNull(to, "to"));
        return new ZoneEditModel(next);
    }

    /** Moves every corner by the same amount, so the whole shape moves. */
    public ZoneEditModel moveAll(double dLat, double dLng) {
        List<GeoPoint> next = new ArrayList<>();
        for (GeoPoint c : corners) {
            next.add(new GeoPoint(c.lat() + dLat, c.lng() + dLng));
        }
        return new ZoneEditModel(next);
    }

    /** Inserts a new corner on an edge, between corner edge and the next one (the last edge closes the shape). */
    public ZoneEditModel insertCorner(int edge, GeoPoint at) {
        Objects.checkIndex(edge, corners.size());
        List<GeoPoint> next = new ArrayList<>(corners);
        next.add(edge + 1, Objects.requireNonNull(at, "at"));
        return new ZoneEditModel(next);
    }

    /** Deletes a corner, unless the shape would have fewer than MIN_CORNERS corners. */
    public ZoneEditModel deleteCorner(int index) {
        Objects.checkIndex(index, corners.size());
        if (!canDeleteCorner()) {
            return this;
        }
        List<GeoPoint> next = new ArrayList<>(corners);
        next.remove(index);
        return new ZoneEditModel(next);
    }

    /** Returns whether a corner may be deleted (more than MIN_CORNERS corners). */
    public boolean canDeleteCorner() {
        return corners.size() > MIN_CORNERS;
    }

    /** Finds the middle of an edge. */
    public GeoPoint edgeMidpoint(int index) {
        GeoPoint a = corners.get(index);
        GeoPoint b = corners.get((index + 1) % corners.size());
        return new GeoPoint((a.lat() + b.lat()) / 2, (a.lng() + b.lng()) / 2);
    }

    /** Returns why the shape cannot be saved, or null if it can. */
    public String problem() {
        if (corners.size() < MIN_CORNERS) {
            return "A restricted area needs at least " + MIN_CORNERS + " corners.";
        }
        List<String> problems = PolygonValidator.findProblems(corners, false);
        return problems.isEmpty() ? null : String.join(" ", problems);
    }

    /** Returns whether the shape can be saved. */
    public boolean isValid() {
        return problem() == null;
    }

    /** The corner under a screen point. */
    public static int cornerAt(List<double[]> screen, double x, double y, double tolerance) {
        return nearest(screen, x, y, tolerance);
    }

    /** The edge whose midpoint handle is under a screen point. */
    public static int edgeMidpointAt(List<double[]> screen, double x, double y, double tolerance) {
        List<double[]> midpoints = new ArrayList<>();
        for (int i = 0; i < screen.size(); i++) {
            double[] a = screen.get(i);
            double[] b = screen.get((i + 1) % screen.size());
            midpoints.add(new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2});
        }
        return nearest(midpoints, x, y, tolerance);
    }

    /** Tells whether a screen point lies inside the shape on the screen (even-odd rule). */
    public static boolean inside(List<double[]> screen, double x, double y) {
        boolean in = false;
        for (int i = 0, j = screen.size() - 1; i < screen.size(); j = i++) {
            double[] a = screen.get(i);
            double[] b = screen.get(j);
            if ((a[1] > y) != (b[1] > y) && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) {
                in = !in;
            }
        }
        return in;
    }

    private static int nearest(List<double[]> points, double x, double y, double tolerance) {
        int best = -1;
        double bestDistance = tolerance * tolerance;
        for (int i = 0; i < points.size(); i++) {
            double dx = points.get(i)[0] - x;
            double dy = points.get(i)[1] - y;
            double d = dx * dx + dy * dy;
            if (d <= bestDistance) {
                best = i;
                bestDistance = d;
            }
        }
        return best;
    }
}
