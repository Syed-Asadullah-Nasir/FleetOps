package com.fleetops.service.fleet;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.ValidationException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.locationtech.jts.algorithm.LineIntersector;
import org.locationtech.jts.algorithm.Orientation;
import org.locationtech.jts.algorithm.RobustLineIntersector;
import org.locationtech.jts.geom.Coordinate;

/**
 * Checks that a list of points describes a usable polygon (FR-13, also FR-72 for restricted areas).
 *
 * <p>A polygon is valid when it is closed, has at least three different points, no two edges cross
 * or touch except neighbours at their shared point, and it has no degenerate spike, that is, no point
 * where the boundary goes out and comes straight back along the same line. Every problem is reported
 * with the point numbers as they appear in the input (counting from 1) and the coordinates as
 * [lat, lng], so the Administrator can find it in the file.
 *
 * <p>The check works on a flat map of latitude and longitude, like the rest of the geometry code.
 */
public final class PolygonValidator {

    private PolygonValidator() {
    }

    /**
     * Lists every problem of a polygon.
     *
     * @param points the points in order
     * @param mustBeClosed {@code true} if the last point must repeat the first, as in the fleet file;
     *        {@code false} if the polygon is closed automatically (a repeated first point is then allowed)
     * @return the problems in plain words; empty if the polygon is valid
     * @throws NullPointerException if the list or a point is {@code null}
     */
    public static List<String> findProblems(List<GeoPoint> points, boolean mustBeClosed) {
        Objects.requireNonNull(points, "points");
        points.forEach(p -> Objects.requireNonNull(p, "point"));
        List<String> problems = new ArrayList<>();
        int count = points.size();
        boolean closed = count > 1 && points.get(0).equals(points.get(count - 1));
        if (mustBeClosed && !closed) {
            problems.add(count == 0 ? "The polygon has no points."
                    : "The polygon is not closed: the last point " + format(points.get(count - 1))
                            + " must repeat the first point " + format(points.get(0)) + ".");
        }

        List<Corner> ring = corners(points, closed);
        if (ring.size() < 3) {
            problems.add("The polygon needs at least 3 different points but has " + ring.size() + ".");
            return problems;
        }
        findSpikes(ring, problems);
        findCrossings(ring, problems);
        return problems;
    }

    /**
     * Throws if a polygon has any problem.
     *
     * @param points the points in order
     * @param mustBeClosed see {@link #findProblems(List, boolean)}
     * @param field the input field to name in the exception, for example {@code navigableWater}
     * @throws ValidationException listing every problem
     */
    public static void validate(List<GeoPoint> points, boolean mustBeClosed, String field) {
        List<String> problems = findProblems(points, mustBeClosed);
        if (!problems.isEmpty()) {
            throw new ValidationException(field, "The polygon is not valid:\n- " + String.join("\n- ", problems));
        }
    }

    /** A point of the ring with its number in the input. */
    private record Corner(int number, GeoPoint point) {
        Coordinate coordinate() {
            return new Coordinate(point.getLng(), point.getLat());
        }

        String describe() {
            return "point " + number + " " + format(point);
        }
    }

    /** Drops a repeated closing point and points that repeat their predecessor. */
    private static List<Corner> corners(List<GeoPoint> points, boolean closed) {
        int last = closed ? points.size() - 1 : points.size();
        List<Corner> ring = new ArrayList<>();
        for (int i = 0; i < last; i++) {
            GeoPoint p = points.get(i);
            if (ring.isEmpty() || !ring.get(ring.size() - 1).point().equals(p)) {
                ring.add(new Corner(i + 1, p));
            }
        }
        if (ring.size() > 1 && ring.get(0).point().equals(ring.get(ring.size() - 1).point())) {
            ring.remove(ring.size() - 1);
        }
        return ring;
    }

    private static void findSpikes(List<Corner> ring, List<String> problems) {
        int n = ring.size();
        for (int i = 0; i < n; i++) {
            Coordinate a = ring.get((i - 1 + n) % n).coordinate();
            Coordinate b = ring.get(i).coordinate();
            Coordinate c = ring.get((i + 1) % n).coordinate();
            boolean collinear = Orientation.index(a, b, c) == Orientation.COLLINEAR;
            double dot = (b.x - a.x) * (c.x - b.x) + (b.y - a.y) * (c.y - b.y);
            if (collinear && dot < 0) {
                problems.add("The polygon has a degenerate spike at " + ring.get(i).describe()
                        + ": the boundary goes out to this point and comes straight back along the same line.");
            }
        }
    }

    private static void findCrossings(List<Corner> ring, List<String> problems) {
        int n = ring.size();
        LineIntersector intersector = new RobustLineIntersector();
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean neighbours = j == i + 1 || (i == 0 && j == n - 1);
                if (neighbours) {
                    continue;
                }
                Corner a = ring.get(i);
                Corner b = ring.get((i + 1) % n);
                Corner c = ring.get(j);
                Corner d = ring.get((j + 1) % n);
                intersector.computeIntersection(a.coordinate(), b.coordinate(), c.coordinate(), d.coordinate());
                if (intersector.hasIntersection()) {
                    Coordinate at = intersector.getIntersection(0);
                    problems.add("The polygon edges cross: the edge from " + a.describe() + " to " + b.describe()
                            + (intersector.isProper() ? " crosses" : " touches") + " the edge from " + c.describe()
                            + " to " + d.describe() + " near " + format(new GeoPoint(at.y, at.x)) + ".");
                }
            }
        }
    }

    private static String format(GeoPoint p) {
        DecimalFormat number = new DecimalFormat("0.00####", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return "[" + number.format(p.getLat()) + ", " + number.format(p.getLng()) + "]";
    }
}
