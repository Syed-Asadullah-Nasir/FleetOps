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
 *   <li>One vessel keeps today's look: it is drawn on the port. From two vessels on they stand on a ring of
 *       {@link #RADIUS_PX} pixels around the port (the same look at every zoom), starting at the top and going
 *       clockwise, newest arrival first.</li>
 *   <li>At most {@link #MAX_ON_RING} vessels are on the ring. From the next vessel on, one "+N" chip takes the
 *       next place on the ring; N is the number of vessels not drawn.</li>
 *   <li>The selected vessel is always drawn: if it is among the hidden ones, it takes the place of the oldest
 *       vessel on the ring, which becomes hidden.</li>
 *   <li>Only the first {@link #NAMED} vessels get a name; the selected one always does.</li>
 *   <li>The ring moves inward when it would run over the edge of the map (the lines still lead to the port).</li>
 *   <li>The ring is turned in steps of {@value #STEP_DEGREES} degrees to the place where it covers least of
 *       the screen's edges and the overlays; it starts at the top when that is free.</li>
 *   <li>When the ring would run into another port, the port is drawn as one chip "anchor N" instead.</li>
 * </ul>
 */
public final class PortClusterLayout {

    /** Distance of the vessel markers from the port, in pixels; the same at every zoom. */
    public static final double RADIUS_PX = 32;

    /** The most vessels drawn on the ring; the rest go into the "+N" chip. */
    public static final int MAX_ON_RING = 6;

    /** How many vessels get a name on the ring. */
    public static final int NAMED = 3;

    /** Side of the box a marker with its badges occupies, in pixels. */
    public static final double FOOTPRINT_PX = 27;

    /** How far outside the ring the "+N" chip sits, in pixels, so it does not cover the markers next to it. */
    public static final double OVERFLOW_OFFSET_PX = 22;

    /** Step of the search for a free turn of the ring, in degrees. */
    public static final int STEP_DEGREES = 15;

    /** Half the size of a port square with its margin, in pixels. */
    private static final double PORT_CLEARANCE_PX = 12;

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
     * @param slots the vessels drawn, in ring order (newest first); empty when collapsed
     * @param overflowChip the box of the "+N" chip, or {@code null}
     * @param hidden how many vessels are not drawn on the ring (all of them when collapsed)
     * @param collapsed whether the port is drawn as one chip because the ring would not fit
     * @param portChip the box of the collapsed chip, or {@code null}
     * @param ring whether the vessels stand on a ring (two or more)
     */
    public record Cluster(List<Slot> slots, Box overflowChip, int hidden, boolean collapsed, Box portChip,
            boolean ring) {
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
     * @param otherPorts the screen positions of the other ports
     * @param overflowSize the size of the "+N" chip
     * @param portChipSize the size of the collapsed port chip
     * @return the layout
     */
    public static Cluster layout(double cx, double cy, List<Integer> newestFirst, Integer selectedId, Box screen,
            List<Box> obstacles, List<double[]> otherPorts, double[] overflowSize, double[] portChipSize) {
        int n = newestFirst.size();
        if (n == 0) {
            return new Cluster(List.of(), null, 0, false, null, false);
        }
        if (n == 1) {
            return new Cluster(List.of(new Slot(newestFirst.get(0), cx, cy, true)), null, 0, false, null, false);
        }
        double reach = RADIUS_PX + FOOTPRINT_PX / 2;
        for (double[] other : otherPorts) {
            if (Math.hypot(other[0] - cx, other[1] - cy) < reach + PORT_CLEARANCE_PX) {
                Box chip = new Box(cx + PORT_CLEARANCE_PX - 4, cy - portChipSize[1] / 2, portChipSize[0], portChipSize[1]);
                return new Cluster(List.of(), null, n, true, chip, false);
            }
        }
        double margin = overflowReach(n > MAX_ON_RING, overflowSize);
        double rx = Math.max(screen.x() + margin, Math.min(cx, screen.x() + screen.width() - margin));
        double ry = Math.max(screen.y() + margin, Math.min(cy, screen.y() + screen.height() - margin));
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
        return new Cluster(slots, chip, n - onRing.size(), false, null, true);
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
