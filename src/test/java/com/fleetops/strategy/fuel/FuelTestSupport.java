package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.List;

final class FuelTestSupport {

    private FuelTestSupport() {
    }

    static Vessel vessel(Double burnPerNm, double speedKnots, double fuelOnBoardT) {
        Vessel vessel = new Vessel("V-1", "Aurora", "Container", 9000, fuelOnBoardT, 0.5, speedKnots, new GeoPoint(25, 55));
        vessel.setFuelBurnPerNm(burnPerNm);
        return vessel;
    }

    static RouteResult route(double degrees) {
        return RouteResult.of(List.of(new GeoPoint(0, 50), new GeoPoint(0, 50 + degrees)), 0);
    }
}
