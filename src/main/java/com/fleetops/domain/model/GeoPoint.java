package com.fleetops.domain.model;

import jakarta.persistence.Embeddable;
import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * A position on the earth as decimal degrees in the order [latitude, longitude] (NFR-25).
 *
 * <p>A {@code GeoPoint} never changes after it is created, so it can be shared safely. It is a
 * record, which also lets Hibernate store it as two columns inside the owning table.
 *
 * @param lat latitude in decimal degrees, from -90 to 90
 * @param lng longitude in decimal degrees, from -180 to 180
 */
@Embeddable
public record GeoPoint(double lat, double lng) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Mean radius of the earth in nautical miles (6371.0088 km divided by 1.852 km per nautical mile). */
    public static final double EARTH_RADIUS_NM = 6371.0088 / 1.852;

    /**
     * Creates a point and checks the ranges.
     *
     * @throws IllegalArgumentException if a value is outside its range or is not a number
     */
    public GeoPoint {
        if (Double.isNaN(lat) || lat < -90.0 || lat > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90 but was " + lat);
        }
        if (Double.isNaN(lng) || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180 but was " + lng);
        }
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
     * Returns the point as {@code [lat, lng]}.
     *
     * @return a short text form
     */
    @Override
    public String toString() {
        return "[" + lat + ", " + lng + "]";
    }
}
