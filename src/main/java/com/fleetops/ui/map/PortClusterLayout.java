package com.fleetops.ui.map;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;

/** Where the vessels at one port are drawn (approved extension "Port cluster display", UI only). */
public final class PortClusterLayout {

    public static final double RADIUS_PX = 38;
    public static final int MAX_ON_RING = 6;
    public static final int NAMED = 3;
    public static final double FOOTPRINT_PX = 30;
    public static final double OVERFLOW_OFFSET_PX = 22;
    public static final int STEP_DEGREES = 15;
    public static final double TILE_GAP_PX = 8;
    public static final double EDGE_MARGIN_PX = 4;

    private PortClusterLayout() {
    }

    /** One vessel on the ring. */
    public record Slot(int vesselId, double x, double y, boolean named) {
    }

    /** Where the vessels of one port are drawn. */
    public record Cluster(List<Slot> slots, Box overflowChip, int hidden, boolean collapsed, Box portChip,
            boolean ring, boolean visible) {
    }

    /** Lays out the vessels of one port. */
    public static Cluster layout(double cx, double cy, List<Integer> newestFirst, Integer selectedId, Box screen,
            List<Box> obstacles, boolean ringMode, double[] overflowSize, double[] tileSize) {
        int n = newestFirst.size();
        if (n == 0) {
            return new Cluster(List.of(), null, 0, false, null, false, true);
        }
        if (!isVisible(cx, cy, screen)) {
            return new Cluster(List.of(), null, n, false, null, false, false);
        }
        if (!ringMode) {
            return new Cluster(List.of(), null, n, true, tile(cx, cy, tileSize, screen), false, true);
        }
        double margin = overflowReach(n > MAX_ON_RING, overflowSize);
        double rx = clampShift(cx, screen.x() + margin, screen.x() + screen.width() - margin);
        double ry = clampShift(cy, screen.y() + margin, screen.y() + screen.height() - margin);
        List<Integer> onRing = new ArrayList<>(newestFirst.subList(0, Math.min(n, MAX_ON_RING)));
        boolean overflow = n > MAX_ON_RING;
        if (overflow && selectedId != null && !onRing.contains(selectedId) && newestFirst.contains(selectedId)) {
            onRing.set(onRing.size() - 1, selectedId);
        }
        int places = onRing.size() + (overflow ? 1 : 0);
        int bestTurn = 0;
        double bestCost = Double.MAX_VALUE;
        for (int k = 0; k < 360 / STEP_DEGREES; k++) {
            int turn = (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * STEP_DEGREES;
            double cost = cost(rx, ry, places, turn, onRing.size(), overflow, overflowSize, screen, obstacles);
            if (cost < bestCost - 1e-9) {
                bestCost = cost;
                bestTurn = turn;
            }
            if (cost == 0) {
                break;
            }
        }
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < onRing.size(); i++) {
            double[] at = place(rx, ry, i, places, bestTurn);
            boolean named = i < NAMED || onRing.get(i).equals(selectedId);
            slots.add(new Slot(onRing.get(i), at[0], at[1], named));
        }
        Box chip = null;
        if (overflow) {
            double[] at = place(rx, ry, onRing.size(), places, bestTurn, OVERFLOW_OFFSET_PX);
            chip = Box.centred(at[0], at[1], overflowSize[0], overflowSize[1]);
        }
        return new Cluster(slots, chip, n - onRing.size(), false, null, true, true);
    }

    static boolean isVisible(double cx, double cy, Box screen) {
        return cx >= screen.x() - EDGE_MARGIN_PX && cx <= screen.x() + screen.width() + EDGE_MARGIN_PX
                && cy >= screen.y() - EDGE_MARGIN_PX && cy <= screen.y() + screen.height() + EDGE_MARGIN_PX;
    }

    private static double clampShift(double value, double min, double max) {
        double inside = max < min ? (min + max) / 2 : Math.max(min, Math.min(max, value));
        return Math.max(value - RADIUS_PX, Math.min(value + RADIUS_PX, inside));
    }

    private static Box tile(double cx, double cy, double[] size, Box screen) {
        double x = cx + TILE_GAP_PX;
        if (x + size[0] > screen.x() + screen.width()) {
            x = cx - TILE_GAP_PX - size[0];
        }
        double y = Math.max(screen.y(), Math.min(cy - size[1] / 2, screen.y() + screen.height() - size[1]));
        return new Box(x, y, size[0], size[1]);
    }

    static double[] place(double cx, double cy, int index, int places, int turnDegrees) {
        return place(cx, cy, index, places, turnDegrees, 0);
    }

    private static double[] place(double cx, double cy, int index, int places, int turnDegrees, double outward) {
        double angle = Math.toRadians(turnDegrees + 360.0 * index / places);
        double r = RADIUS_PX + outward;
        return new double[] {cx + r * Math.sin(angle), cy - r * Math.cos(angle)};
    }

    private static double overflowReach(boolean overflow, double[] overflowSize) {
        double markers = RADIUS_PX + FOOTPRINT_PX / 2;
        return overflow ? Math.max(markers, RADIUS_PX + OVERFLOW_OFFSET_PX + Math.max(overflowSize[0], overflowSize[1]) / 2)
                : markers;
    }

    private static double cost(double cx, double cy, int places, int turn, int vessels, boolean overflow,
            double[] overflowSize, Box screen, List<Box> obstacles) {
        double total = 0;
        for (int i = 0; i < places; i++) {
            double[] at = i < vessels ? place(cx, cy, i, places, turn) : place(cx, cy, i, places, turn, OVERFLOW_OFFSET_PX);
            Box box = i < vessels ? Box.centred(at[0], at[1], FOOTPRINT_PX, FOOTPRINT_PX)
                    : Box.centred(at[0], at[1], overflowSize[0], overflowSize[1]);
            total += outside(box, screen);
            for (Box obstacle : obstacles) {
                total += overlap(box, obstacle);
            }
        }
        return total;
    }

    private static double overlap(Box a, Box b) {
        double w = Math.min(a.x() + a.width(), b.x() + b.width()) - Math.max(a.x(), b.x());
        double h = Math.min(a.y() + a.height(), b.y() + b.height()) - Math.max(a.y(), b.y());
        return w > 0 && h > 0 ? w * h : 0;
    }

    private static double outside(Box box, Box screen) {
        return box.width() * box.height() - overlap(box, screen);
    }
}
