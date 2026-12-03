package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;
import java.util.function.DoubleSupplier;

final class BurnRates {

    private BurnRates() {
    }

    static double burnPerNm(Vessel vessel, DoubleSupplier defaultBurnPerNm) {
        Double own = vessel.getFuelBurnPerNm();
        double rate = own != null ? own : defaultBurnPerNm.getAsDouble();
        if (Double.isNaN(rate) || Double.isInfinite(rate) || rate < 0) {
            throw new IllegalArgumentException("The fuel burn rate must be zero or more but was " + rate);
        }
        return rate;
    }

    static void check(RouteResult route, Vessel vessel) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(vessel, "vessel");
        if (!route.isFound()) {
            throw new IllegalArgumentException("There is no route to estimate the fuel for");
        }
    }
}
