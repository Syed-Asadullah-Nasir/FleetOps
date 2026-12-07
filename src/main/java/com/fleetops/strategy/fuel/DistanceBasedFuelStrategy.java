package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;
import java.util.function.DoubleSupplier;

/** Estimates the fuel as route distance times burn rate (FR-34). */
public class DistanceBasedFuelStrategy implements FuelStrategy {

    private final DoubleSupplier defaultBurnPerNm;

    /** Creates the strategy. */
    public DistanceBasedFuelStrategy(DoubleSupplier defaultBurnPerNm) {
        this.defaultBurnPerNm = Objects.requireNonNull(defaultBurnPerNm, "defaultBurnPerNm");
    }

    @Override
    public double estimateFuel(RouteResult route, Vessel vessel) {
        BurnRates.check(route, vessel);
        return route.getDistanceNm() * BurnRates.burnPerNm(vessel, defaultBurnPerNm);
    }
}
