package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;
import java.util.function.DoubleSupplier;

/**
 * Finds the burn rate and checks the input the fuel strategies share (FR-33).
 */
final class BurnRates {

    private BurnRates() {
    }

    /**
     * Returns the burn rate of a vessel: its own rate if it has one, otherwise the system default.
     *
     * @param vessel the vessel
     * @param defaultBurnPerNm gives the system default in tons per nautical mile
     * @return the burn rate in tons per nautical mile
     * @throws IllegalArgumentException if the rate is not a number or is negative
     */
    static double burnPerNm(Vessel vessel, DoubleSupplier defaultBurnPerNm) {
        Double own = vessel.getFuelBurnPerNm();
        double rate = own != null ? own : defaultBurnPerNm.getAsDouble();
        if (Double.isNaN(rate) || Double.isInfinite(rate) || rate < 0) {
            throw new IllegalArgumentException("The fuel burn rate must be zero or more but was " + rate);
        }
        return rate;
    }

    /**
     * Checks that a route can be used for an estimate.
     *
     * @param route the route
     * @param vessel the vessel
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the route was not found
     */
    static void check(RouteResult route, Vessel vessel) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(vessel, "vessel");
        if (!route.isFound()) {
            throw new IllegalArgumentException("There is no route to estimate the fuel for");
        }
    }
}
