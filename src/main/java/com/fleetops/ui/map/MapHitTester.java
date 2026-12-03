package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import java.util.function.Function;

/** Finds what is under the mouse: the vessel or port nearest a click, and the restricted area that contains a point. */
public final class MapHitTester {

    private MapHitTester() {
    }

    /** Tells whether a point lies inside a polygon (ray casting on latitude and longitude). */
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

    /** Returns the item drawn nearest to a screen position, if it is close enough to count as clicked. */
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

    /** Returns the topmost polygon that contains a point, for example the restricted area under the mouse. */
    public static <T> T topmostContaining(List<T> items, Function<T, List<GeoPoint>> corners, GeoPoint point) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (contains(corners.apply(items.get(i)), point)) {
                return items.get(i);
            }
        }
        return null;
    }
}
