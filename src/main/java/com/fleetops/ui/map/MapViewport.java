package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.Collection;

/**
 * Turns [latitude, longitude] into screen pixels and back, and keeps the pan and zoom of the map. It
 * uses no Swing, so it can be unit-tested.
 *
 * <p>The projection is equirectangular: one degree of latitude is {@link #getScale()} pixels, and one
 * degree of longitude is that times the cosine of a reference latitude, so the region keeps its shape.
 * The reference latitude is set by {@link #fitTo}; panning does not change it, so shapes do not wobble.
 * Screen y grows downwards, so north is up.
 */
public final class MapViewport {

    /** The smallest zoom, in pixels per degree of latitude. */
    public static final double MIN_SCALE = 10;
    /** The largest zoom, in pixels per degree of latitude (about 1 pixel per 12 metres). */
    public static final double MAX_SCALE = 5000;
    /** Nautical miles in one degree of latitude. */
    public static final double NM_PER_DEGREE = 60.0;

    private static final double DEFAULT_SCALE = 60;

    private int width = 1;
    private int height = 1;
    private double centerLat;
    private double centerLng;
    private double scale = DEFAULT_SCALE;
    private double stretch = 1;
    private long version;

    /**
     * Creates a viewport centred on (0, 0) at a medium zoom; call {@link #fitTo} once data is known.
     */
    public MapViewport() {
        // defaults above
    }

    /**
     * An area in degrees.
     *
     * @param minLat the southern edge
     * @param minLng the western edge
     * @param maxLat the northern edge
     * @param maxLng the eastern edge
     */
    public record Bounds(double minLat, double minLng, double maxLat, double maxLng) {

        /**
         * Returns the smallest area that holds every point.
         *
         * @param points the points
         * @return the area, or {@code null} if there are no points
         */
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

        /**
         * Returns the point in the middle.
         *
         * @return the point in the middle
         */
        public GeoPoint center() {
            return new GeoPoint((minLat + maxLat) / 2, (minLng + maxLng) / 2);
        }

        /**
         * Tells whether a point is inside this area.
         *
         * @param point a point
         * @return whether the point lies inside or on the edge of this area
         */
        public boolean contains(GeoPoint point) {
            return point.lat() >= minLat && point.lat() <= maxLat && point.lng() >= minLng && point.lng() <= maxLng;
        }
    }

    /**
     * Sets the size of the drawing area. The centre stays where it is.
     *
     * @param newWidth the width in pixels; values below 1 count as 1
     * @param newHeight the height in pixels; values below 1 count as 1
     */
    public void setSize(int newWidth, int newHeight) {
        int w = Math.max(1, newWidth);
        int h = Math.max(1, newHeight);
        if (w != width || h != height) {
            width = w;
            height = h;
            version++;
        }
    }

    /**
     * Returns the width of the drawing area in pixels.
     *
     * @return the width of the drawing area in pixels
     */
    public int getWidth() {
        return width;
    }

    /**
     * Returns the height of the drawing area in pixels.
     *
     * @return the height of the drawing area in pixels
     */
    public int getHeight() {
        return height;
    }

    /**
     * Returns the zoom in pixels per degree of latitude.
     *
     * @return the zoom in pixels per degree of latitude
     */
    public double getScale() {
        return scale;
    }

    /**
     * Returns the point in the middle of the drawing area.
     *
     * @return the point in the middle of the drawing area
     */
    public GeoPoint getCenter() {
        return new GeoPoint(centerLat, centerLng);
    }

    /**
     * A number that changes whenever the projection changes (size, pan, zoom, fit), so that a cached
     * picture of the map can tell that it is out of date.
     *
     * @return the current version
     */
    public long version() {
        return version;
    }

    /**
     * Converts a longitude to a screen position.
     *
     * @param lng a longitude in degrees
     * @return the screen x of that longitude
     */
    public double screenX(double lng) {
        return width / 2.0 + (lng - centerLng) * scale * stretch;
    }

    /**
     * Converts a latitude to a screen position.
     *
     * @param lat a latitude in degrees
     * @return the screen y of that latitude
     */
    public double screenY(double lat) {
        return height / 2.0 - (lat - centerLat) * scale;
    }

    /**
     * Returns the geographic point under a screen position. Points beyond the poles or the date line
     * are clamped to the valid range.
     *
     * @param x the screen x
     * @param y the screen y
     * @return the point
     */
    public GeoPoint toGeo(double x, double y) {
        double lng = centerLng + (x - width / 2.0) / (scale * stretch);
        double lat = centerLat - (y - height / 2.0) / scale;
        return new GeoPoint(clamp(lat, -90, 90), clamp(lng, -180, 180));
    }

    /**
     * Moves the map with the mouse: the content moves by the given number of pixels.
     *
     * @param dx pixels to the right
     * @param dy pixels down
     */
    public void pan(double dx, double dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        centerLng = clamp(centerLng - dx / (scale * stretch), -180, 180);
        centerLat = clamp(centerLat + dy / scale, -90, 90);
        version++;
    }

    /**
     * Moves the map so that a position is in the middle of the view; the zoom stays as it is.
     *
     * @param point the position to centre on
     */
    public void centreOn(GeoPoint point) {
        if (point == null || width <= 0 || height <= 0) {
            return;
        }
        pan(width / 2.0 - screenX(point.lng()), height / 2.0 - screenY(point.lat()));
    }

    /**
     * Zooms in or out while the point under the given screen position stays where it is, as when
     * turning the mouse wheel. The zoom stays between {@link #MIN_SCALE} and {@link #MAX_SCALE}.
     *
     * @param factor more than 1 zooms in, less than 1 zooms out
     * @param x the screen x that stays fixed
     * @param y the screen y that stays fixed
     */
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

    /**
     * Zooms in or out around the middle of the drawing area.
     *
     * @param factor more than 1 zooms in, less than 1 zooms out
     */
    public void zoom(double factor) {
        zoomAt(factor, width / 2.0, height / 2.0);
    }

    /**
     * Shows the whole area with a margin, as large as fits ("fit to water"). Its middle latitude becomes
     * the reference latitude of the projection.
     *
     * @param bounds the area to show; {@code null} does nothing
     * @param marginPx the free space kept on every side, in pixels
     */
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

    /**
     * Returns the area that is visible now.
     *
     * @return the area that is visible now
     */
    public Bounds visibleBounds() {
        GeoPoint topLeft = toGeo(0, 0);
        GeoPoint bottomRight = toGeo(width, height);
        return new Bounds(bottomRight.lat(), topLeft.lng(), topLeft.lat(), bottomRight.lng());
    }

    /**
     * Returns nautical miles per pixel, measured north-south.
     *
     * @return nautical miles per pixel, measured north-south
     */
    public double nmPerPixel() {
        return NM_PER_DEGREE / scale;
    }

    /**
     * Picks a round length for the scale bar: 1, 2 or 5 times a power of ten nautical miles, as long as
     * possible without being longer than {@code maxPx}.
     *
     * @param maxPx the longest the bar may be, in pixels
     * @return the length in nautical miles
     */
    public double scaleBarNm(double maxPx) {
        return niceBelow(maxPx * nmPerPixel());
    }

    /**
     * Picks the spacing of the degree grid: the smallest of 0.1, 0.25, 0.5, 1, 2, 5 or 10 degrees whose
     * lines are at least {@code minPx} pixels apart.
     *
     * @param minPx the least distance between two grid lines, in pixels
     * @return the spacing in degrees
     */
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
