package com.fleetops.ui.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Decides which names the map shows, so that they do not overlap. */
public final class LabelLayout {

    public static final double PADDING = 3;
    public static final double PORT_DECLUTTER_BAR_NM = 100;

    private LabelLayout() {
    }

    /** A rectangle on the screen. */
    public record Box(double x, double y, double width, double height) {

        /** Returns a box of the given size centred on a point. */
        public static Box centred(double cx, double cy, double width, double height) {
            return new Box(cx - width / 2, cy - height / 2, width, height);
        }

        /** Tells whether this box overlaps another one. */
        public boolean intersects(Box other) {
            return x < other.x + other.width && other.x < x + width && y < other.y + other.height
                    && other.y < y + height;
        }

        /** Makes a larger box with the same middle. */
        public Box grow(double pad) {
            return new Box(x - pad, y - pad, width + 2 * pad, height + 2 * pad);
        }
    }

    /** A name that may be drawn. */
    public record Candidate<K>(K key, MapLabel.Kind kind, Box box, boolean forced) {
    }

    /** The smallest zoom at which a kind of name is shown, in pixels per degree of latitude. */
    public static double minScale(MapLabel.Kind kind) {
        return switch (kind) {
            case SEA, COUNTRY -> 0;
            case STRAIT -> 110;
            case PORT -> 70;
            case VESSEL -> 140;
        };
    }

    /** The order in which kinds of name are placed; higher goes first. */
    public static int priority(MapLabel.Kind kind) {
        return switch (kind) {
            case SEA -> 50;
            case STRAIT -> 40;
            case PORT -> 30;
            case COUNTRY -> 20;
            case VESSEL -> 10;
        };
    }

    /** Places names that must never be dropped, such as port names. */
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

    /** Tells whether port names are decluttered at a zoom. */
    public static boolean declutterPortNames(double scaleBarNm) {
        return scaleBarNm > PORT_DECLUTTER_BAR_NM;
    }

    /** Places names where there is room and leaves out the others. */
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

    /** A name with the places it may be drawn at. */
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

    private static double outside(Box box, Box screen) {
        double w = Math.min(box.x() + box.width(), screen.x() + screen.width()) - Math.max(box.x(), screen.x());
        double h = Math.min(box.y() + box.height(), screen.y() + screen.height()) - Math.max(box.y(), screen.y());
        double inside = Math.max(0, w) * Math.max(0, h);
        return box.width() * box.height() - inside;
    }

    /** Chooses the names to draw. */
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
