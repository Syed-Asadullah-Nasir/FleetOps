package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The points of the map's measure tool and the straight-line distances between them (approved extension,
 * UI only). Distances use {@link GeoPoint#distanceNmTo}, the same great-circle (haversine) distance the
 * routing code uses for route lengths. It is not a route: it ignores the navigable water and the
 * restricted areas. Kept in memory only; nothing is stored or audited. Pure, unit-tested.
 */
public final class MeasureModel {

    /** Shown with the total, so nobody takes it for a route. */
    public static final String NOTE = "Straight-line distance - ignores restricted areas";

    private final List<GeoPoint> points = new ArrayList<>();

    /** Creates a measurement without points (distance 0 NM). */
    public MeasureModel() {
        // the point list starts empty
    }

    /**
     * Adds a point at the end.
     *
     * @param point the clicked position
     */
    public void add(GeoPoint point) {
        points.add(Objects.requireNonNull(point, "point"));
    }

    /** Removes the last point; nothing happens without points. */
    public void removeLast() {
        if (!points.isEmpty()) {
            points.remove(points.size() - 1);
        }
    }

    /** Removes every point. */
    public void clear() {
        points.clear();
    }

    /**
     * Returns the points in the order they were clicked.
     *
     * @return the points in the order they were clicked
     */
    public List<GeoPoint> points() {
        return List.copyOf(points);
    }

    /**
     * Returns the length of each leg in nautical miles, one fewer than the points.
     *
     * @return the length of each leg in nautical miles, one fewer than the points
     */
    public List<Double> legsNm() {
        List<Double> legs = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            legs.add(points.get(i - 1).distanceNmTo(points.get(i)));
        }
        return legs;
    }

    /**
     * Returns the sum of the legs in nautical miles; 0 with zero or one point.
     *
     * @return the sum of the legs in nautical miles; 0 with zero or one point
     */
    public double totalNm() {
        return legsNm().stream().mapToDouble(Double::doubleValue).sum();
    }

    /**
     * Formats a distance as the measure tool shows it.
     *
     * @param nm the distance in nautical miles
     * @return for example {@code 12.3 NM}
     */
    public static String format(double nm) {
        return String.format(Locale.ROOT, "%.1f NM", nm);
    }
}
