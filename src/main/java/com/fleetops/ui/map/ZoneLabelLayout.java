package com.fleetops.ui.map;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Decides where the name of a restricted area is written inside the area, like the names of the seas: at a
 * point inside the polygon, in a font scaled to the polygon's width on the screen between {@link #MIN_FONT} and
 * {@link #MAX_FONT}, and not at all when the polygon on the screen is too small for the smallest font. The full
 * "name · risk" text is the area's tooltip (FR-22). Pure (no Swing): the panel measures the text once and passes
 * its width and height per point of font size.
 *
 * <p>How: horizontal lines are laid through the part of the polygon that is on the screen. For each font size,
 * largest first, the label takes the widest free stretch inside the polygon whose lines at the top, middle and
 * bottom of the text all have room for the text with a margin ({@link #FILL}). The first size that fits wins, so
 * a wide area gets the largest font and a narrow one a smaller font, never smaller than {@link #MIN_FONT}.
 *
 * <p>Names are shown while the scale bar shows {@link #MAX_BAR_NM} or less ({@link #showNames}). An area too small
 * on the screen for the text gets its name centred on the area in {@link #FALLBACK_FONT}, reaching past its edge
 * ({@link #placeOrCentre}); the tooltip with the full text stays at every zoom.
 */
public final class ZoneLabelLayout {

    /** The smallest font size of a zone label, in points; below it the label is not drawn. */
    public static final float MIN_FONT = 8f;
    /** The largest font size of a zone label, in points, however large the area is on the screen. */
    public static final float MAX_FONT = 14f;
    /** The share of the free width inside the area that the text may take. */
    public static final double FILL = 0.85;
    /** The longest scale bar, in nautical miles, at which the zone names are shown; zoomed out further they are hidden. */
    public static final double MAX_BAR_NM = 100;
    /** The small fixed font size of a name centred on an area that is too small for it, in points. */
    public static final float FALLBACK_FONT = 8f;
    /** Steps between the font sizes tried, in points. */
    static final float FONT_STEP = 0.5f;
    /** How many horizontal lines are tried through the area. */
    static final int SCAN_LINES = 24;

    private ZoneLabelLayout() {
    }

    /**
     * Where a zone label is drawn.
     *
     * @param x the middle of the text
     * @param y the vertical middle of the text
     * @param fontSize the font size in points
     * @param box the box the text takes
     * @param inside {@code true} when the text lies inside the area, {@code false} when it is centred on an area
     *        too small for it and may reach past its edge
     */
    public record Label(double x, double y, float fontSize, Box box, boolean inside) {
    }

    /**
     * Tells whether the zone names are shown at a zoom.
     *
     * @param scaleBarNm the length the scale bar shows, in nautical miles
     * @return {@code true} up to {@link #MAX_BAR_NM}, {@code false} for a longer bar
     */
    public static boolean showNames(double scaleBarNm) {
        return scaleBarNm <= MAX_BAR_NM;
    }

    /**
     * Places a label inside a polygon as {@link #place} does or, when the polygon is too small for the smallest
     * font, centres it on the polygon in {@link #FALLBACK_FONT}; the text may then reach past the edge.
     *
     * @param corners the polygon's corners on the screen as {x, y}
     * @param widthPerPoint the width of the text per point of font size, in pixels
     * @param heightPerPoint the height of the text per point of font size, in pixels
     * @param screen the visible area
     * @return the label, or empty when the polygon has fewer than three corners or its middle is off the screen
     */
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

    /** The area centroid of a polygon, or the middle of its bounds when it has no area. */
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

    /**
     * Places a label inside a polygon.
     *
     * @param corners the polygon's corners on the screen as {x, y}; a repeated first corner is allowed
     * @param widthPerPoint the width of the text per point of font size, in pixels
     * @param heightPerPoint the height of the text per point of font size, in pixels
     * @param screen the visible area; the label is kept inside it
     * @return the label, or empty when the polygon on the screen is too small for {@link #MIN_FONT}
     */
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

    /**
     * The free width around {@code cx} on the middle stretch that the lines at the top and bottom of the text
     * also have.
     */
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
        // The text is centred on cx, so only the nearer side counts twice.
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

    /**
     * The stretches of a horizontal line that lie inside the polygon (even-odd rule), cut to the screen.
     *
     * @param corners the polygon
     * @param y the line
     * @param screen the visible area
     * @return the stretches as {left, right}, left to right
     */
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
