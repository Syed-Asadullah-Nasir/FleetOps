package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.PolygonValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The shape of a restricted area while the Administrator edits it with the mouse (FR-18, approved extension "Edit a
 * zone with the mouse"): move a corner, move the whole shape, insert a corner on an edge, delete a corner, and tell
 * whether the shape is valid. Each operation returns a new model; nothing is saved. The hit tests work on screen
 * points the map passes in, so the model needs no Swing and is unit-tested. The validity check is the same as the
 * service's ({@link PolygonValidator}: at least 3 corners, no crossing edges), so the screen and the service agree.
 *
 * @param corners the corners in order, without a repeated first corner
 */
public record ZoneEditModel(List<GeoPoint> corners) {

    /** The fewest corners a restricted area may have (FR-72). */
    public static final int MIN_CORNERS = 3;

    /**
     * Checks the corners and keeps a copy of them.
     *
     * @throws NullPointerException if the list or a corner is {@code null}
     */
    public ZoneEditModel {
        corners = List.copyOf(Objects.requireNonNull(corners, "corners"));
    }

    /**
     * Moves one corner.
     *
     * @param index the corner
     * @param to its new position
     * @return the changed shape
     * @throws IndexOutOfBoundsException for an unknown corner
     */
    public ZoneEditModel moveCorner(int index, GeoPoint to) {
        List<GeoPoint> next = new ArrayList<>(corners);
        next.set(index, Objects.requireNonNull(to, "to"));
        return new ZoneEditModel(next);
    }

    /**
     * Moves every corner by the same amount, so the whole shape moves.
     *
     * @param dLat degrees of latitude to add
     * @param dLng degrees of longitude to add
     * @return the moved shape
     */
    public ZoneEditModel moveAll(double dLat, double dLng) {
        List<GeoPoint> next = new ArrayList<>();
        for (GeoPoint c : corners) {
            next.add(new GeoPoint(c.lat() + dLat, c.lng() + dLng));
        }
        return new ZoneEditModel(next);
    }

    /**
     * Inserts a new corner on an edge, between corner {@code edge} and the next one (the last edge closes the shape).
     *
     * @param edge the edge, numbered as its first corner
     * @param at the new corner
     * @return the shape with one more corner; the new corner has the index {@code edge + 1}
     * @throws IndexOutOfBoundsException for an unknown edge
     */
    public ZoneEditModel insertCorner(int edge, GeoPoint at) {
        Objects.checkIndex(edge, corners.size());
        List<GeoPoint> next = new ArrayList<>(corners);
        next.add(edge + 1, Objects.requireNonNull(at, "at"));
        return new ZoneEditModel(next);
    }

    /**
     * Deletes a corner, unless the shape would have fewer than {@link #MIN_CORNERS} corners.
     *
     * @param index the corner
     * @return the shape without the corner, or this shape when it has only {@link #MIN_CORNERS} corners
     * @throws IndexOutOfBoundsException for an unknown corner
     */
    public ZoneEditModel deleteCorner(int index) {
        Objects.checkIndex(index, corners.size());
        if (!canDeleteCorner()) {
            return this;
        }
        List<GeoPoint> next = new ArrayList<>(corners);
        next.remove(index);
        return new ZoneEditModel(next);
    }

    /**
     * Returns whether a corner may be deleted (more than {@link #MIN_CORNERS} corners).
     *
     * @return whether a corner may be deleted (more than {@link #MIN_CORNERS} corners)
     */
    public boolean canDeleteCorner() {
        return corners.size() > MIN_CORNERS;
    }

    /**
     * Finds the middle of an edge.
     *
     * @param index a corner
     * @return the middle of the edge from that corner to the next one (the handle that inserts a corner there)
     */
    public GeoPoint edgeMidpoint(int index) {
        GeoPoint a = corners.get(index);
        GeoPoint b = corners.get((index + 1) % corners.size());
        return new GeoPoint((a.lat() + b.lat()) / 2, (a.lng() + b.lng()) / 2);
    }

    /**
     * Why the shape cannot be saved, or {@code null} when it can: fewer than 3 corners or crossing edges, in plain
     * words, as the service would say.
     *
     * @return the problem, or {@code null}
     */
    public String problem() {
        if (corners.size() < MIN_CORNERS) {
            return "A restricted area needs at least " + MIN_CORNERS + " corners.";
        }
        List<String> problems = PolygonValidator.findProblems(corners, false);
        return problems.isEmpty() ? null : String.join(" ", problems);
    }

    /**
     * Returns whether the shape can be saved.
     *
     * @return whether the shape can be saved
     */
    public boolean isValid() {
        return problem() == null;
    }

    // --- hit tests on screen points -------------------------------------------------------------------

    /**
     * The corner under a screen point.
     *
     * @param screen the corners on the screen as {x, y}, in the order of the model
     * @param x the point
     * @param y the point
     * @param tolerance how far from a corner still counts, in pixels
     * @return the nearest corner within the tolerance, or -1
     */
    public static int cornerAt(List<double[]> screen, double x, double y, double tolerance) {
        return nearest(screen, x, y, tolerance);
    }

    /**
     * The edge whose midpoint handle is under a screen point.
     *
     * @param screen the corners on the screen as {x, y}
     * @param x the point
     * @param y the point
     * @param tolerance how far from a midpoint still counts, in pixels
     * @return the edge (numbered as its first corner) whose midpoint is nearest within the tolerance, or -1
     */
    public static int edgeMidpointAt(List<double[]> screen, double x, double y, double tolerance) {
        List<double[]> midpoints = new ArrayList<>();
        for (int i = 0; i < screen.size(); i++) {
            double[] a = screen.get(i);
            double[] b = screen.get((i + 1) % screen.size());
            midpoints.add(new double[] {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2});
        }
        return nearest(midpoints, x, y, tolerance);
    }

    /**
     * Tells whether a screen point lies inside the shape on the screen (even-odd rule).
     *
     * @param screen the corners on the screen as {x, y}
     * @param x the point
     * @param y the point
     * @return {@code true} if it is inside
     */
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
