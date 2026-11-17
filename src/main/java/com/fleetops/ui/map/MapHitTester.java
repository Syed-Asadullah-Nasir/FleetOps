package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import java.util.function.Function;

/**
 * Finds what is under the mouse: the vessel or port nearest a click, and the restricted area that
 * contains a point. It uses no Swing, so it can be unit-tested.
 */
public final class MapHitTester {

    private MapHitTester() {
    }

    /**
     * Tells whether a point lies inside a polygon (ray casting on latitude and longitude). Points exactly
     * on an edge may count either way. The polygon may be given closed (first corner repeated) or open.
     *
     * @param polygon the corners in order
     * @param point the point
     * @return {@code true} if the point is inside; {@code false} for fewer than three corners
     */
    public static boolean contains(List<GeoPoint> polygon, GeoPoint point) {
        int n = polygon.size();
        if (n < 3) {
            return false;
        }
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            GeoPoint a = polygon.get(i);
            GeoPoint b = polygon.get(j);
            if ((a.lat() > point.lat()) != (b.lat() > point.lat())) {
                double crossLng = a.lng() + (point.lat() - a.lat()) * (b.lng() - a.lng()) / (b.lat() - a.lat());
                if (point.lng() < crossLng) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }

    /**
     * Returns the item drawn nearest to a screen position, if it is close enough to count as clicked.
     *
     * @param <T> the kind of item, for example a vessel or a port
     * @param items the items
     * @param position where each item is
     * @param viewport the current projection
     * @param x the screen x of the mouse
     * @param y the screen y of the mouse
     * @param tolerancePx how far from the item a click still hits it, in pixels
     * @return the nearest item within the tolerance, or {@code null}; on a tie the later item wins,
     *         because it is drawn on top
     */
    public static <T> T nearest(List<T> items, Function<T, GeoPoint> position, MapViewport viewport, double x,
            double y, double tolerancePx) {
        T best = null;
        double bestDistance = tolerancePx * tolerancePx;
        for (T item : items) {
            GeoPoint p = position.apply(item);
            double dx = viewport.screenX(p.lng()) - x;
            double dy = viewport.screenY(p.lat()) - y;
            double d = dx * dx + dy * dy;
            if (d <= bestDistance) {
                best = item;
                bestDistance = d;
            }
        }
        return best;
    }

    /**
     * Returns the topmost polygon that contains a point, for example the restricted area under the mouse.
     *
     * @param <T> the kind of item
     * @param items the items in drawing order (the last one is drawn on top)
     * @param corners the corners of each item
     * @param point the point
     * @return the last item that contains the point, or {@code null}
     */
    public static <T> T topmostContaining(List<T> items, Function<T, List<GeoPoint>> corners, GeoPoint point) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (contains(corners.apply(items.get(i)), point)) {
                return items.get(i);
            }
        }
        return null;
    }
}
