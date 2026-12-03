package com.fleetops.ui.map;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Places the name of a restricted area inside its polygon. */
public final class ZoneLabelLayout {

    public static final float MIN_FONT = 8f;
    public static final float MAX_FONT = 14f;
    public static final double FILL = 0.85;
    public static final double MAX_BAR_NM = 100;
    public static final float FALLBACK_FONT = 8f;
    static final float FONT_STEP = 0.5f;
    static final int SCAN_LINES = 24;

    private ZoneLabelLayout() {
    }

    /** Where a zone label is drawn. */
    public record Label(double x, double y, float fontSize, Box box, boolean inside) {
    }

    /** Tells whether the zone names are shown at a zoom. */
    public static boolean showNames(double scaleBarNm) {
        return scaleBarNm <= MAX_BAR_NM;
    }

    /** Places a label inside a polygon, or centred on it when the polygon is too small. */
    public static Optional<Label> placeOrCentre(List<double[]> corners, double widthPerPoint, double heightPerPoint,
            Box screen) {
        Optional<Label> inside = place(corners, widthPerPoint, heightPerPoint, screen);
        if (inside.isPresent() || corners.size() < 3 || widthPerPoint <= 0 || heightPerPoint <= 0) {
            return inside;
        }
        double[] middle = centroid(corners);
        Box box = Box.centred(middle[0], middle[1], widthPerPoint * FALLBACK_FONT, heightPerPoint * FALLBACK_FONT);
        if (!box.intersects(screen)) {
            return Optional.empty();
        }
        return Optional.of(new Label(middle[0], middle[1], FALLBACK_FONT, box, false));
    }

    static double[] centroid(List<double[]> corners) {
        double area = 0;
        double cx = 0;
        double cy = 0;
        int n = corners.size();
        for (int i = 0; i < n; i++) {
            double[] p = corners.get(i);
            double[] q = corners.get((i + 1) % n);
            double cross = p[0] * q[1] - q[0] * p[1];
            area += cross;
            cx += (p[0] + q[0]) * cross;
            cy += (p[1] + q[1]) * cross;
        }
        if (Math.abs(area) < 1e-9) {
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double minY = Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            for (double[] c : corners) {
                minX = Math.min(minX, c[0]);
                maxX = Math.max(maxX, c[0]);
                minY = Math.min(minY, c[1]);
                maxY = Math.max(maxY, c[1]);
            }
            return new double[] {(minX + maxX) / 2, (minY + maxY) / 2};
        }
        return new double[] {cx / (3 * area), cy / (3 * area)};
    }

    /** Places a label inside a polygon. */
    public static Optional<Label> place(List<double[]> corners, double widthPerPoint, double heightPerPoint,
            Box screen) {
        if (corners.size() < 3 || widthPerPoint <= 0 || heightPerPoint <= 0) {
            return Optional.empty();
        }
        double minY = Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (double[] c : corners) {
            minY = Math.min(minY, c[1]);
            maxY = Math.max(maxY, c[1]);
        }
        double top = Math.max(minY, screen.y());
        double bottom = Math.min(maxY, screen.y() + screen.height());
        for (float size = MAX_FONT; size >= MIN_FONT - 1e-6; size -= FONT_STEP) {
            double w = widthPerPoint * size;
            double h = heightPerPoint * size;
            double from = top + h / 2;
            double to = bottom - h / 2;
            if (to < from) {
                continue;
            }
            Label best = null;
            double bestRoom = 0;
            double middle = (minY + maxY) / 2;
            for (int i = 0; i < SCAN_LINES; i++) {
                double y = from + (to - from) * (i + 0.5) / SCAN_LINES;
                for (double[] stretch : intervals(corners, y, screen)) {
                    double cx = (stretch[0] + stretch[1]) / 2;
                    double room = freeWidth(corners, cx, y - h / 2, y + h / 2, stretch, screen);
                    boolean better = room > bestRoom + 1e-9 || (best != null && Math.abs(room - bestRoom) <= 1e-9
                            && Math.abs(y - middle) < Math.abs(best.y() - middle));
                    if (room * FILL >= w && better) {
                        bestRoom = room;
                        best = new Label(cx, y, size, Box.centred(cx, y, w, h), true);
                    }
                }
            }
            if (best != null) {
                return Optional.of(best);
            }
        }
        return Optional.empty();
    }

    private static double freeWidth(List<double[]> corners, double cx, double topY, double bottomY,
            double[] middle, Box screen) {
        double left = middle[0];
        double right = middle[1];
        for (double y : new double[] {topY, bottomY}) {
            double[] around = containing(intervals(corners, y, screen), cx);
            if (around == null) {
                return 0;
            }
            left = Math.max(left, around[0]);
            right = Math.min(right, around[1]);
        }
        return 2 * Math.min(cx - left, right - cx);
    }

    private static double[] containing(List<double[]> stretches, double x) {
        for (double[] s : stretches) {
            if (s[0] <= x && x <= s[1]) {
                return s;
            }
        }
        return null;
    }

    static List<double[]> intervals(List<double[]> corners, double y, Box screen) {
        List<Double> xs = new ArrayList<>();
        int n = corners.size();
        for (int i = 0; i < n; i++) {
            double[] p = corners.get(i);
            double[] q = corners.get((i + 1) % n);
            if ((p[1] <= y && y < q[1]) || (q[1] <= y && y < p[1])) {
                xs.add(p[0] + (y - p[1]) * (q[0] - p[0]) / (q[1] - p[1]));
            }
        }
        xs.sort(Double::compare);
        List<double[]> stretches = new ArrayList<>();
        double minX = screen.x();
        double maxX = screen.x() + screen.width();
        for (int i = 0; i + 1 < xs.size(); i += 2) {
            double a = Math.max(xs.get(i), minX);
            double b = Math.min(xs.get(i + 1), maxX);
            if (b > a) {
                stretches.add(new double[] {a, b});
            }
        }
        return stretches;
    }
}
