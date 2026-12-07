package com.fleetops.ui.map;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;

/** Places map chips so they do not overlap and stay on screen (FR-22). */
public final class ChipLayout {

    public static final double GAP = 4;

    private ChipLayout() {
    }

    /** Places the chips one after another in the given order. */
    public static List<Box> place(List<Box> desired, List<Box> fixed, Box area) {
        List<Box> blockers = new ArrayList<>(fixed);
        List<Box> placed = new ArrayList<>();
        for (Box wish : desired) {
            Box best = clamp(wish, area);
            if (overlap(best, blockers) > 0) {
                best = freeSpot(best, blockers, area);
            }
            placed.add(best);
            blockers.add(best);
        }
        return placed;
    }

    private static Box freeSpot(Box start, List<Box> blockers, Box area) {
        List<Box> spots = new ArrayList<>();
        for (Box blocker : blockers) {
            spots.add(clamp(new Box(start.x(), blocker.y() + blocker.height() + GAP, start.width(), start.height()), area));
            spots.add(clamp(new Box(start.x(), blocker.y() - start.height() - GAP, start.width(), start.height()), area));
            spots.add(clamp(new Box(blocker.x() + blocker.width() + GAP, start.y(), start.width(), start.height()), area));
            spots.add(clamp(new Box(blocker.x() - start.width() - GAP, start.y(), start.width(), start.height()), area));
        }
        Box best = start;
        double bestOverlap = overlap(start, blockers);
        double bestMove = 0;
        for (Box spot : spots) {
            double overlap = overlap(spot, blockers);
            double move = Math.hypot(spot.x() - start.x(), spot.y() - start.y());
            if (overlap < bestOverlap - 1e-9 || (Math.abs(overlap - bestOverlap) <= 1e-9 && overlap == 0 && move < bestMove)) {
                best = spot;
                bestOverlap = overlap;
                bestMove = move;
            }
        }
        return best;
    }

    static Box clamp(Box box, Box area) {
        double x = Math.max(area.x(), Math.min(box.x(), area.x() + area.width() - box.width()));
        double y = Math.max(area.y(), Math.min(box.y(), area.y() + area.height() - box.height()));
        return new Box(x, y, box.width(), box.height());
    }

    static double overlap(Box box, List<Box> blockers) {
        double total = 0;
        for (Box blocker : blockers) {
            double w = Math.min(box.x() + box.width(), blocker.x() + blocker.width()) - Math.max(box.x(), blocker.x());
            double h = Math.min(box.y() + box.height(), blocker.y() + blocker.height()) - Math.max(box.y(), blocker.y());
            if (w > 0 && h > 0) {
                total += w * h;
            }
        }
        return total;
    }
}
