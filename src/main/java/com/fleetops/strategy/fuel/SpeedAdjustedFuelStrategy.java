package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;
import java.util.function.DoubleSupplier;

/** Estimates the fuel from the route distance, the burn rate and the speed of the vessel. */
public class SpeedAdjustedFuelStrategy implements FuelStrategy {

    public static final double DEFAULT_REFERENCE_SPEED_KNOTS = 14.0;

    private final DoubleSupplier defaultBurnPerNm;
    private final double referenceSpeedKnots;

    /** Creates the strategy with the default reference speed. */
    public SpeedAdjustedFuelStrategy(DoubleSupplier defaultBurnPerNm) {
        this(defaultBurnPerNm, DEFAULT_REFERENCE_SPEED_KNOTS);
    }

    /** Creates the strategy. */
    public SpeedAdjustedFuelStrategy(DoubleSupplier defaultBurnPerNm, double referenceSpeedKnots) {
        if (!(referenceSpeedKnots > 0) || Double.isInfinite(referenceSpeedKnots)) {
            throw new IllegalArgumentException("The reference speed must be greater than 0 but was " + referenceSpeedKnots);
        }
        this.defaultBurnPerNm = Objects.requireNonNull(defaultBurnPerNm, "defaultBurnPerNm");
        this.referenceSpeedKnots = referenceSpeedKnots;
    }

    /** Returns the factor by which the burn rate of a vessel is multiplied. */
    public double speedFactor(Vessel vessel) {
        double speed = vessel.getSpeedKnots();
        if (!(speed > 0) || Double.isInfinite(speed)) {
            throw new IllegalArgumentException("The vessel speed must be greater than 0 but was " + speed);
        }
        double ratio = speed / referenceSpeedKnots;
        return ratio * ratio;
    }

    @Override
    public double estimateFuel(RouteResult route, Vessel vessel) {
        BurnRates.check(route, vessel);
        return route.getDistanceNm() * BurnRates.burnPerNm(vessel, defaultBurnPerNm) * speedFactor(vessel);
    }
}
