package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * A position on the earth as decimal degrees in the order [latitude, longitude] (NFR-25).
 *
 * <p>A {@code GeoPoint} never changes after it is created, so it can be shared safely.
 */
public final class GeoPoint implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Mean radius of the earth in nautical miles (6371.0088 km divided by 1.852 km per nautical mile). */
    public static final double EARTH_RADIUS_NM = 6371.0088 / 1.852;

    private final double lat;
    private final double lng;

    /**
     * Creates a point.
     *
     * @param lat latitude in decimal degrees, from -90 to 90
     * @param lng longitude in decimal degrees, from -180 to 180
     * @throws IllegalArgumentException if a value is outside its range or is not a number
     */
    public GeoPoint(double lat, double lng) {
        if (Double.isNaN(lat) || lat < -90.0 || lat > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90 but was " + lat);
        }
        if (Double.isNaN(lng) || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180 but was " + lng);
        }
        this.lat = lat;
        this.lng = lng;
    }

    /**
     * Returns the latitude.
     *
     * @return latitude in decimal degrees
     */
    public double getLat() {
        return lat;
    }

    /**
     * Returns the longitude.
     *
     * @return longitude in decimal degrees
     */
    public double getLng() {
        return lng;
    }

    /**
     * Calculates the great-circle distance to another point with the haversine formula.
     *
     * @param other the other point
     * @return the distance in nautical miles
     */
    public double distanceNmTo(GeoPoint other) {
        Objects.requireNonNull(other, "other");
        double phi1 = Math.toRadians(lat);
        double phi2 = Math.toRadians(other.lat);
        double deltaPhi = Math.toRadians(other.lat - lat);
        double deltaLambda = Math.toRadians(other.lng - lng);

        double sinPhi = Math.sin(deltaPhi / 2);
        double sinLambda = Math.sin(deltaLambda / 2);
        double a = sinPhi * sinPhi + Math.cos(phi1) * Math.cos(phi2) * sinLambda * sinLambda;
        // Rounding can push a slightly outside [0, 1]; clamp so asin never returns NaN.
        double c = 2 * Math.asin(Math.sqrt(Math.min(1.0, Math.max(0.0, a))));
        return EARTH_RADIUS_NM * c;
    }

    /**
     * Two points are equal when both coordinates are equal.
     *
     * @param o the object to compare with
     * @return {@code true} if {@code o} is a point with the same latitude and longitude
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof GeoPoint other)) {
            return false;
        }
        return Double.compare(lat, other.lat) == 0 && Double.compare(lng, other.lng) == 0;
    }

    /**
     * Returns a hash code that matches {@link #equals(Object)}.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(lat, lng);
    }

    /**
     * Returns the point as {@code [lat, lng]}.
     *
     * @return a short text form
     */
    @Override
    public String toString() {
        return "[" + lat + ", " + lng + "]";
    }
}
