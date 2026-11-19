package com.fleetops.ui.map;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the vessels at one port are drawn (approved extension "Port cluster display", UI only). It uses no
 * Swing, so it can be unit-tested; the panel passes pixel positions in and draws what comes out.
 *
 * <p>Rules:
 * <ul>
 *   <li>Only a port whose square lies on the screen is drawn; for any other port nothing is drawn (no ring,
 *       no tile, no lines).</li>
 *   <li><b>Tile mode</b> (zoomed out: the scale bar shows more than 1 NM): the port gets one small tile "anchor N"
 *       beside its square, also for a single vessel; no vessel marker is drawn.</li>
 *   <li><b>Ring mode</b> (the scale bar shows 1 NM or less): the vessels stand on a ring of {@link #RADIUS_PX}
 *       pixels around the port (the same look at every zoom), starting at the top and going clockwise, newest
 *       arrival first; a single vessel stands at the top, next to the square, not on it.</li>
 *   <li>At most {@link #MAX_ON_RING} vessels are on the ring. From the next vessel on, one "+N" chip takes the
 *       next place, just outside the ring; N is the number of vessels not drawn.</li>
 *   <li>The selected vessel is always drawn on the ring: if it is among the hidden ones, it takes the place of
 *       the oldest vessel on the ring, which becomes hidden.</li>
 *   <li>Only the first {@link #NAMED} vessels get a name; the selected one always does.</li>
 *   <li>A ring that would cross the edge of the map moves inward, by at most {@link #RADIUS_PX} (the lines
 *       still lead to the port), and it is turned in steps of {@value #STEP_DEGREES} degrees to where it covers
 *       least of the edges and the overlays; it starts at the top when that is free.</li>
 * </ul>
 */
public final class PortClusterLayout {

    /** Distance of the vessel markers from the port, in pixels; the same at every zoom. */
    public static final double RADIUS_PX = 38;

    /** The most vessels drawn on the ring; the rest go into the "+N" chip. */
    public static final int MAX_ON_RING = 6;

    /** How many vessels get a name on the ring. */
    public static final int NAMED = 3;

    /** Side of the box a marker with its badges occupies, in pixels. */
    public static final double FOOTPRINT_PX = 30;

    /** How far outside the ring the "+N" chip sits, in pixels, so it does not cover the markers next to it. */
    public static final double OVERFLOW_OFFSET_PX = 22;

    /** Step of the search for a free turn of the ring, in degrees. */
    public static final int STEP_DEGREES = 15;

    /** Gap between the port's square and its tile, in pixels. */
    public static final double TILE_GAP_PX = 8;

    /** How far outside the screen a port's square may lie and still be drawn, in pixels. */
    public static final double EDGE_MARGIN_PX = 4;

    private PortClusterLayout() {
    }

    /**
     * One vessel on the ring.
     *
     * @param vesselId the vessel
     * @param x the middle of its marker
     * @param y the middle of its marker
     * @param named whether its name is drawn
     */
    public record Slot(int vesselId, double x, double y, boolean named) {
    }

    /**
     * The result.
     *
     * @param slots the vessels drawn on the ring, in ring order (newest first); empty for a tile or a hidden port
     * @param overflowChip the box of the "+N" chip, or {@code null}
     * @param hidden how many vessels are not drawn on the ring (all of them for a tile)
     * @param collapsed whether the port is drawn as one tile (tile mode)
     * @param portChip the box of the tile, or {@code null}
     * @param ring whether the vessels stand on a ring (ring mode)
     * @param visible whether anything is drawn for the port; {@code false} when its square is off the screen
     */
    public record Cluster(List<Slot> slots, Box overflowChip, int hidden, boolean collapsed, Box portChip,
            boolean ring, boolean visible) {
    }

    /**
     * Lays out the vessels of one port.
     *
     * @param cx the screen x of the port
     * @param cy the screen y of the port
     * @param newestFirst the ids of the vessels at the port, newest arrival first
     * @param selectedId the selected vessel, or {@code null}
     * @param screen the drawing area
     * @param obstacles overlays the ring should not cover (legend, scale bar, north arrow, cards)
     * @param ringMode {@code true} when zoomed in so far that the vessels stand on a ring, {@code false} for a tile
     * @param overflowSize the size of the "+N" chip
     * @param tileSize the size of the tile
     * @return the layout
     */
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

    /** Whether the port's square lies on the screen (within {@link #EDGE_MARGIN_PX} outside it at most). */
    static boolean isVisible(double cx, double cy, Box screen) {
        return cx >= screen.x() - EDGE_MARGIN_PX && cx <= screen.x() + screen.width() + EDGE_MARGIN_PX
                && cy >= screen.y() - EDGE_MARGIN_PX && cy <= screen.y() + screen.height() + EDGE_MARGIN_PX;
    }

    /** Moves the ring's middle inside [min, max], but never more than {@link #RADIUS_PX} away from the port. */
    private static double clampShift(double value, double min, double max) {
        double inside = max < min ? (min + max) / 2 : Math.max(min, Math.min(max, value));
        return Math.max(value - RADIUS_PX, Math.min(value + RADIUS_PX, inside));
    }

    /** The tile beside the port's square: on the right, or on the left near the right edge; inside the screen. */
    private static Box tile(double cx, double cy, double[] size, Box screen) {
        double x = cx + TILE_GAP_PX;
        if (x + size[0] > screen.x() + screen.width()) {
            x = cx - TILE_GAP_PX - size[0];
        }
        double y = Math.max(screen.y(), Math.min(cy - size[1] / 2, screen.y() + screen.height() - size[1]));
        return new Box(x, y, size[0], size[1]);
    }

    /** The middle of place {@code index} of {@code places} on the ring turned by {@code turnDegrees}. */
    static double[] place(double cx, double cy, int index, int places, int turnDegrees) {
        return place(cx, cy, index, places, turnDegrees, 0);
    }

    private static double[] place(double cx, double cy, int index, int places, int turnDegrees, double outward) {
        double angle = Math.toRadians(turnDegrees + 360.0 * index / places);
        double r = RADIUS_PX + outward;
        return new double[] {cx + r * Math.sin(angle), cy - r * Math.cos(angle)};
    }

    /** How far from the port the farthest drawn thing can reach: the markers, or the chip beyond them. */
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
