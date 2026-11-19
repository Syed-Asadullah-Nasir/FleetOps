package com.fleetops.service.fleet;

import com.fleetops.domain.model.GeoPoint;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Tells whether a vessel is at a port: its position lies within the position tolerance of the port (the
 * system setting {@link PositionCheck#TOLERANCE_KEY}, FR-14). Nothing is stored; it is derived each time from
 * the position and the ports. Pure, unit-tested.
 */
public final class PortProximity {

    private PortProximity() {
    }

    /**
     * Finds the port a position is at.
     *
     * @param <T> the kind of port, for example {@code Port} or {@code MapSnapshot.PortMark}
     * @param position the vessel position, or {@code null}
     * @param ports the ports to look at
     * @param location gives the location of a port; a port without a location is skipped
     * @param toleranceNm the position tolerance in nautical miles
     * @return the nearest port at most {@code toleranceNm} away, or empty
     */
    public static <T> Optional<T> portAt(GeoPoint position, Collection<? extends T> ports,
            Function<? super T, GeoPoint> location, double toleranceNm) {
        Objects.requireNonNull(ports, "ports");
        Objects.requireNonNull(location, "location");
        if (position == null || !(toleranceNm >= 0)) {
            return Optional.empty();
        }
        T nearest = null;
        double best = Double.MAX_VALUE;
        for (T port : ports) {
            GeoPoint at = location.apply(port);
            double distance = at == null ? Double.MAX_VALUE : at.distanceNmTo(position);
            if (distance <= toleranceNm && distance < best) {
                nearest = port;
                best = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /**
     * Tells whether a position is at one given place.
     *
     * @param position the vessel position, or {@code null}
     * @param place the place, for example a port's location, or {@code null}
     * @param toleranceNm the position tolerance in nautical miles
     * @return {@code true} if both are known and at most {@code toleranceNm} apart
     */
    public static boolean isAt(GeoPoint position, GeoPoint place, double toleranceNm) {
        return position != null && place != null && position.distanceNmTo(place) <= toleranceNm;
    }
}
