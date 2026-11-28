package com.fleetops.ui.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Decides which names the map shows at the current zoom, so that they neither overlap each other nor
 * cover markers, and the map does not get cluttered when zoomed out. It uses no Swing, so it can be
 * unit-tested; the painter measures the text and passes boxes in.
 *
 * <p>Rules:
 * <ul>
 *   <li>Each kind of name has a smallest zoom ({@link #minScale}): seas and countries are always
 *       candidates, the strait, ports and vessels only when zoomed in far enough.</li>
 *   <li>Names are placed by priority ({@link #priority}); a name that would overlap a name already
 *       placed, or an obstacle such as a vessel marker or the legend, is left out.</li>
 *   <li>A name that lies completely outside the drawing area is left out.</li>
 * </ul>
 */
public final class LabelLayout {

    /** Free space kept around each name, in pixels. */
    public static final double PADDING = 3;

    /**
     * The scale bar length, in nautical miles, beyond which the map is decluttered: with a longer bar (zoomed out
     * further) port names that would collide with another name or a marker are hidden (their port's tooltip still
     * gives the name). At this bar and closer in, every port name is drawn ({@link #placeAlways}).
     */
    public static final double PORT_DECLUTTER_BAR_NM = 100;

    private LabelLayout() {
    }

    /**
     * A rectangle on the screen.
     *
     * @param x the left edge
     * @param y the top edge
     * @param width the width
     * @param height the height
     */
    public record Box(double x, double y, double width, double height) {

        /**
         * Returns a box of the given size centred on a point.
         *
         * @param cx the middle x
         * @param cy the middle y
         * @param width the width
         * @param height the height
         * @return the box
         */
        public static Box centred(double cx, double cy, double width, double height) {
            return new Box(cx - width / 2, cy - height / 2, width, height);
        }

        /**
         * Tells whether this box overlaps another one.
         *
         * @param other another box
         * @return whether the two boxes share any area
         */
        public boolean intersects(Box other) {
            return x < other.x + other.width && other.x < x + width && y < other.y + other.height
                    && other.y < y + height;
        }

        /**
         * Makes a larger box with the same middle.
         *
         * @param pad pixels to add on every side
         * @return a larger box with the same middle
         */
        public Box grow(double pad) {
            return new Box(x - pad, y - pad, width + 2 * pad, height + 2 * pad);
        }
    }

    /**
     * A name that may be drawn.
     *
     * @param <K> what the name belongs to, for example a {@link MapLabel} or a vessel id
     * @param key what the name belongs to
     * @param kind the kind of name
     * @param box where the text would be drawn
     * @param forced {@code true} for a name that must be drawn whatever the zoom, for example the name
     *        of the selected vessel; it still goes before every other name
     */
    public record Candidate<K>(K key, MapLabel.Kind kind, Box box, boolean forced) {
    }

    /**
     * The smallest zoom at which a kind of name is shown, in pixels per degree of latitude.
     *
     * @param kind the kind of name
     * @return the zoom; 0 means always
     */
    public static double minScale(MapLabel.Kind kind) {
        return switch (kind) {
            case SEA, COUNTRY -> 0;
            case STRAIT -> 110;
            case PORT -> 70;
            case VESSEL -> 140;
        };
    }

    /**
     * The order in which kinds of name are placed; higher goes first.
     *
     * @param kind the kind of name
     * @return the priority
     */
    public static int priority(MapLabel.Kind kind) {
        return switch (kind) {
            case SEA -> 50;
            case STRAIT -> 40;
            case PORT -> 30;
            case COUNTRY -> 20;
            case VESSEL -> 10;
        };
    }

    /**
     * Places names that must never be dropped, for example port names: each name is tried at its
     * alternative boxes in order and takes the first one that covers no obstacle and no name placed before
     * it and lies inside the screen. If none is free it takes the alternative that covers least, so the name
     * is still drawn.
     *
     * @param <K> what the names belong to
     * @param names the names with their alternative boxes, most wanted first; each needs at least one
     * @param obstacles areas no name should cover
     * @param screen the drawing area
     * @return one candidate per name, in the order of {@code names}, with the box it takes
     */
    public static <K> List<Candidate<K>> placeAlways(List<Alternatives<K>> names, List<Box> obstacles, Box screen) {
        List<Box> taken = new ArrayList<>(obstacles);
        List<Candidate<K>> placed = new ArrayList<>();
        for (Alternatives<K> name : names) {
            Box best = null;
            double bestCost = Double.MAX_VALUE;
            for (Box option : name.options()) {
                double cost = coverage(option.grow(PADDING), taken) + outside(option, screen);
                if (cost < bestCost - 1e-9) {
                    best = option;
                    bestCost = cost;
                }
                if (cost == 0) {
                    break;
                }
            }
            taken.add(best.grow(PADDING));
            placed.add(new Candidate<>(name.key(), name.kind(), best, true));
        }
        return placed;
    }

    /**
     * Tells whether port names are decluttered at a zoom.
     *
     * @param scaleBarNm the length the scale bar shows, in nautical miles
     * @return {@code true} for a bar longer than {@link #PORT_DECLUTTER_BAR_NM} (zoomed out), {@code false} closer in
     */
    public static boolean declutterPortNames(double scaleBarNm) {
        return scaleBarNm > PORT_DECLUTTER_BAR_NM;
    }

    /**
     * Places names where they are free, and leaves out the others (the declutter rule for port names when zoomed
     * out): each name takes the first of its alternative boxes that covers no obstacle and no name placed before
     * it and lies inside the screen; a name with no such box is not drawn.
     *
     * @param <K> what the names belong to
     * @param names the names with their alternative boxes, most wanted first, in the order they are placed
     * @param obstacles areas no name may cover
     * @param screen the drawing area
     * @return the names that are drawn, in the order of {@code names}, with the box each takes
     */
    public static <K> List<Candidate<K>> placeIfFree(List<Alternatives<K>> names, List<Box> obstacles, Box screen) {
        List<Box> taken = new ArrayList<>(obstacles);
        List<Candidate<K>> placed = new ArrayList<>();
        for (Alternatives<K> name : names) {
            for (Box option : name.options()) {
                if (outside(option, screen) == 0 && coverage(option.grow(PADDING), taken) == 0) {
                    taken.add(option.grow(PADDING));
                    placed.add(new Candidate<>(name.key(), name.kind(), option, false));
                    break;
                }
            }
        }
        return placed;
    }

    /**
     * A name with the places it may be drawn at.
     *
     * @param <K> what the name belongs to
     * @param key what the name belongs to
     * @param kind the kind of name
     * @param options the boxes to try in order, most wanted first
     */
    public record Alternatives<K>(K key, MapLabel.Kind kind, List<Box> options) {
    }

    private static double coverage(Box box, List<Box> others) {
        double total = 0;
        for (Box other : others) {
            double w = Math.min(box.x() + box.width(), other.x() + other.width()) - Math.max(box.x(), other.x());
            double h = Math.min(box.y() + box.height(), other.y() + other.height()) - Math.max(box.y(), other.y());
            if (w > 0 && h > 0) {
                total += w * h;
            }
        }
        return total;
    }

    /** The area of a box that lies outside the screen. */
    private static double outside(Box box, Box screen) {
        double w = Math.min(box.x() + box.width(), screen.x() + screen.width()) - Math.max(box.x(), screen.x());
        double h = Math.min(box.y() + box.height(), screen.y() + screen.height()) - Math.max(box.y(), screen.y());
        double inside = Math.max(0, w) * Math.max(0, h);
        return box.width() * box.height() - inside;
    }

    /**
     * Chooses the names to draw.
     *
     * @param <K> what the names belong to
     * @param candidates the names that could be drawn, in a stable order (ties keep this order)
     * @param obstacles areas no name may cover, for example vessel markers, the legend or the header
     * @param scale the current zoom in pixels per degree of latitude
     * @param screen the drawing area
     * @return the names to draw, in the order they were placed
     */
    public static <K> List<Candidate<K>> choose(List<Candidate<K>> candidates, List<Box> obstacles, double scale,
            Box screen) {
        List<Candidate<K>> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparing((Candidate<K> c) -> !c.forced())
                .thenComparing(c -> -priority(c.kind())));
        List<Box> taken = new ArrayList<>();
        obstacles.forEach(o -> taken.add(o));
        List<Candidate<K>> chosen = new ArrayList<>();
        for (Candidate<K> candidate : ordered) {
            if (!candidate.forced() && scale < minScale(candidate.kind())) {
                continue;
            }
            if (!candidate.box().intersects(screen)) {
                continue;
            }
            Box padded = candidate.box().grow(PADDING);
            if (!candidate.forced() && taken.stream().anyMatch(padded::intersects)) {
                continue;
            }
            taken.add(padded);
            chosen.add(candidate);
        }
        return chosen;
    }
}
