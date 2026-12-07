package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** The points of the map's measure tool and the straight-line distances between them (approved extension, UI only). */
public final class MeasureModel {

    public static final String NOTE = "Straight-line distance - ignores restricted areas";

    private final List<GeoPoint> points = new ArrayList<>();

    /** Creates a measurement without points (distance 0 NM). */
    public MeasureModel() {}

    /** Adds a point at the end. */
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

    /** Returns the points in the order they were clicked. */
    public List<GeoPoint> points() {
        return List.copyOf(points);
    }

    /** Returns the length of each leg in nautical miles, one fewer than the points. */
    public List<Double> legsNm() {
        List<Double> legs = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            legs.add(points.get(i - 1).distanceNmTo(points.get(i)));
        }
        return legs;
    }

    /** Returns the sum of the legs in nautical miles; 0 with zero or one point. */
    public double totalNm() {
        return legsNm().stream().mapToDouble(Double::doubleValue).sum();
    }

    /** Formats a distance as the measure tool shows it. */
    public static String format(double nm) {
        return String.format(Locale.ROOT, "%.1f NM", nm);
    }
}
