package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.List;

/** Small builders shared by the fuel tests. */
final class FuelTestSupport {

    private FuelTestSupport() {
    }

    /** A vessel with the given own burn rate (null means: use the system default) and speed. */
    static Vessel vessel(Double burnPerNm, double speedKnots, double fuelOnBoardT) {
        Vessel vessel = new Vessel("V-1", "Aurora", "Container", 9000, fuelOnBoardT, 0.5, speedKnots, new GeoPoint(25, 55));
        vessel.setFuelBurnPerNm(burnPerNm);
        return vessel;
    }

    /** A route along the equator of about {@code degrees * 60} nautical miles. */
    static RouteResult route(double degrees) {
        return RouteResult.of(List.of(new GeoPoint(0, 50), new GeoPoint(0, 50 + degrees)), 0);
    }
}
