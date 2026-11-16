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
         * @param other another box
         * @return whether the two boxes share any area
         */
        public boolean intersects(Box other) {
            return x < other.x + other.width && other.x < x + width && y < other.y + other.height
                    && other.y < y + height;
        }

        /**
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
