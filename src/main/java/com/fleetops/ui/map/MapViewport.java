package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.Collection;

/** Turns [latitude, longitude] into screen pixels and back, and keeps the pan and zoom of the map. */
public final class MapViewport {

    public static final double MIN_SCALE = 10;
    public static final double MAX_SCALE = 5000;
    public static final double NM_PER_DEGREE = 60.0;

    private static final double DEFAULT_SCALE = 60;

    private int width = 1;
    private int height = 1;
    private double centerLat;
    private double centerLng;
    private double scale = DEFAULT_SCALE;
    private double stretch = 1;
    private long version;

    /** Creates a viewport centred on (0, 0) at a medium zoom; call fitTo once data is known. */
    public MapViewport() {}

    /** An area in degrees. */
    public record Bounds(double minLat, double minLng, double maxLat, double maxLng) {

        /** Returns the smallest area that holds every point. */
        public static Bounds of(Collection<GeoPoint> points) {
            if (points == null || points.isEmpty()) {
                return null;
            }
            double minLat = Double.MAX_VALUE;
            double minLng = Double.MAX_VALUE;
            double maxLat = -Double.MAX_VALUE;
            double maxLng = -Double.MAX_VALUE;
            for (GeoPoint p : points) {
                minLat = Math.min(minLat, p.lat());
                minLng = Math.min(minLng, p.lng());
                maxLat = Math.max(maxLat, p.lat());
                maxLng = Math.max(maxLng, p.lng());
            }
            return new Bounds(minLat, minLng, maxLat, maxLng);
        }

        /** Returns the point in the middle. */
        public GeoPoint center() {
            return new GeoPoint((minLat + maxLat) / 2, (minLng + maxLng) / 2);
        }

        /** Tells whether a point is inside this area. */
        public boolean contains(GeoPoint point) {
            return point.lat() >= minLat && point.lat() <= maxLat && point.lng() >= minLng && point.lng() <= maxLng;
        }
    }

    /** Sets the size of the drawing area. */
    public void setSize(int newWidth, int newHeight) {
        int w = Math.max(1, newWidth);
        int h = Math.max(1, newHeight);
        if (w != width || h != height) {
            width = w;
            height = h;
            version++;
        }
    }

    /** Returns the width of the drawing area in pixels. */
    public int getWidth() {
        return width;
    }

    /** Returns the height of the drawing area in pixels. */
    public int getHeight() {
        return height;
    }

    /** Returns the zoom in pixels per degree of latitude. */
    public double getScale() {
        return scale;
    }

    /** Returns the point in the middle of the drawing area. */
    public GeoPoint getCenter() {
        return new GeoPoint(centerLat, centerLng);
    }

    /** Returns a number that changes whenever the projection changes. */
    public long version() {
        return version;
    }

    /** Converts a longitude to a screen position. */
    public double screenX(double lng) {
        return width / 2.0 + (lng - centerLng) * scale * stretch;
    }

    /** Converts a latitude to a screen position. */
    public double screenY(double lat) {
        return height / 2.0 - (lat - centerLat) * scale;
    }

    /** Returns the geographic point under a screen position. */
    public GeoPoint toGeo(double x, double y) {
        double lng = centerLng + (x - width / 2.0) / (scale * stretch);
        double lat = centerLat - (y - height / 2.0) / scale;
        return new GeoPoint(clamp(lat, -90, 90), clamp(lng, -180, 180));
    }

    /** Moves the map with the mouse: the content moves by the given number of pixels. */
    public void pan(double dx, double dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        centerLng = clamp(centerLng - dx / (scale * stretch), -180, 180);
        centerLat = clamp(centerLat + dy / scale, -90, 90);
        version++;
    }

    /** Moves the map so that a position is in the middle of the view; the zoom stays as it is. */
    public void centreOn(GeoPoint point) {
        if (point == null || width <= 0 || height <= 0) {
            return;
        }
        pan(width / 2.0 - screenX(point.lng()), height / 2.0 - screenY(point.lat()));
    }

    /** Zooms while keeping the point under the cursor in place. */
    public void zoomAt(double factor, double x, double y) {
        if (!(factor > 0)) {
            throw new IllegalArgumentException("The zoom factor must be positive");
        }
        double newScale = clamp(scale * factor, MIN_SCALE, MAX_SCALE);
        if (newScale == scale) {
            return;
        }
        double lng = centerLng + (x - width / 2.0) / (scale * stretch);
        double lat = centerLat - (y - height / 2.0) / scale;
        scale = newScale;
        centerLng = lng - (x - width / 2.0) / (scale * stretch);
        centerLat = lat + (y - height / 2.0) / scale;
        version++;
    }

    /** Zooms in or out around the middle of the drawing area. */
    public void zoom(double factor) {
        zoomAt(factor, width / 2.0, height / 2.0);
    }

    /** Shows the whole area with a margin, as large as fits ("fit to water"). */
    public void fitTo(Bounds bounds, int marginPx) {
        if (bounds == null) {
            return;
        }
        GeoPoint middle = bounds.center();
        stretch = Math.max(0.1, Math.cos(Math.toRadians(middle.lat())));
        centerLat = middle.lat();
        centerLng = middle.lng();
        double usableW = Math.max(1, width - 2.0 * marginPx);
        double usableH = Math.max(1, height - 2.0 * marginPx);
        double spanLng = (bounds.maxLng() - bounds.minLng()) * stretch;
        double spanLat = bounds.maxLat() - bounds.minLat();
        double fit = Math.min(spanLng > 0 ? usableW / spanLng : Double.MAX_VALUE,
                spanLat > 0 ? usableH / spanLat : Double.MAX_VALUE);
        scale = clamp(fit == Double.MAX_VALUE ? DEFAULT_SCALE : fit, MIN_SCALE, MAX_SCALE);
        version++;
    }

    /** Returns the area that is visible now. */
    public Bounds visibleBounds() {
        GeoPoint topLeft = toGeo(0, 0);
        GeoPoint bottomRight = toGeo(width, height);
        return new Bounds(bottomRight.lat(), topLeft.lng(), topLeft.lat(), bottomRight.lng());
    }

    /** Returns nautical miles per pixel, measured north-south. */
    public double nmPerPixel() {
        return NM_PER_DEGREE / scale;
    }

    /** Picks a round length for the scale bar. */
    public double scaleBarNm(double maxPx) {
        return niceBelow(maxPx * nmPerPixel());
    }

    /** Picks the spacing of the degree grid. */
    public double gridStepDegrees(double minPx) {
        double[] steps = {0.1, 0.25, 0.5, 1, 2, 5, 10};
        for (double step : steps) {
            if (step * scale * Math.min(1, stretch) >= minPx) {
                return step;
            }
        }
        return steps[steps.length - 1];
    }

    private static double niceBelow(double value) {
        if (!(value > 0)) {
            return 0;
        }
        double power = Math.pow(10, Math.floor(Math.log10(value)));
        for (double m : new double[] {5, 2, 1}) {
            if (m * power <= value) {
                return m * power;
            }
        }
        return power;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
