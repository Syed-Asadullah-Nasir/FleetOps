package com.fleetops.domain.model;

import jakarta.persistence.Embeddable;
import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/** A position on the earth as decimal degrees in the order [latitude, longitude] (NFR-25). */
@Embeddable
public record GeoPoint(double lat, double lng) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final double EARTH_RADIUS_NM = 6371.0088 / 1.852;

    /** Creates a point and checks the ranges. */
    public GeoPoint {
        if (Double.isNaN(lat) || lat < -90.0 || lat > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90 but was " + lat);
        }
        if (Double.isNaN(lng) || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180 but was " + lng);
        }
    }

    /** Returns the latitude. */
    public double getLat() {
        return lat;
    }

    /** Returns the longitude. */
    public double getLng() {
        return lng;
    }

    /** Calculates the great-circle distance to another point with the haversine formula. */
    public double distanceNmTo(GeoPoint other) {
        Objects.requireNonNull(other, "other");
        double phi1 = Math.toRadians(lat);
        double phi2 = Math.toRadians(other.lat);
        double deltaPhi = Math.toRadians(other.lat - lat);
        double deltaLambda = Math.toRadians(other.lng - lng);

        double sinPhi = Math.sin(deltaPhi / 2);
        double sinLambda = Math.sin(deltaLambda / 2);
        double a = sinPhi * sinPhi + Math.cos(phi1) * Math.cos(phi2) * sinLambda * sinLambda;
        // Clamp so rounding cannot make asin return NaN.
        double c = 2 * Math.asin(Math.sqrt(Math.min(1.0, Math.max(0.0, a))));
        return EARTH_RADIUS_NM * c;
    }

    @Override
    public String toString() {
        return "[" + lat + ", " + lng + "]";
    }
}
