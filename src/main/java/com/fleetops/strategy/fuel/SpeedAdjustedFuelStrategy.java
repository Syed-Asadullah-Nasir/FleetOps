package com.fleetops.strategy.fuel;

import com.fleetops.domain.model.Vessel;
import com.fleetops.strategy.route.RouteResult;
import java.util.Objects;
import java.util.function.DoubleSupplier;

/**
 * Estimates the fuel from the route distance, the burn rate and the speed of the vessel.
 *
 * <p>Fuel per nautical mile grows roughly with the square of the speed, so the burn rate is multiplied by
 * the speed factor {@code (vessel speed / reference speed)^2}. A vessel that sails at the reference speed
 * burns exactly the distance-based estimate. The burn rate is the vessel's own rate or the system
 * default (FR-33).
 */
public class SpeedAdjustedFuelStrategy implements FuelStrategy {

    /** Reference speed in knots used when none is given; the typical speed of the TA's fleet. */
    public static final double DEFAULT_REFERENCE_SPEED_KNOTS = 14.0;

    private final DoubleSupplier defaultBurnPerNm;
    private final double referenceSpeedKnots;

    /**
     * Creates the strategy with the default reference speed.
     *
     * @param defaultBurnPerNm gives the system default burn rate in tons per nautical mile
     */
    public SpeedAdjustedFuelStrategy(DoubleSupplier defaultBurnPerNm) {
        this(defaultBurnPerNm, DEFAULT_REFERENCE_SPEED_KNOTS);
    }

    /**
     * Creates the strategy.
     *
     * @param defaultBurnPerNm gives the system default burn rate in tons per nautical mile
     * @param referenceSpeedKnots the speed at which the burn rate applies unchanged, greater than 0
     * @throws IllegalArgumentException if the reference speed is not greater than 0
     */
    public SpeedAdjustedFuelStrategy(DoubleSupplier defaultBurnPerNm, double referenceSpeedKnots) {
        if (!(referenceSpeedKnots > 0) || Double.isInfinite(referenceSpeedKnots)) {
            throw new IllegalArgumentException("The reference speed must be greater than 0 but was " + referenceSpeedKnots);
        }
        this.defaultBurnPerNm = Objects.requireNonNull(defaultBurnPerNm, "defaultBurnPerNm");
        this.referenceSpeedKnots = referenceSpeedKnots;
    }

    /**
     * Returns the factor by which the burn rate of a vessel is multiplied.
     *
     * @param vessel the vessel
     * @return {@code (speed / reference speed)^2}
     * @throws IllegalArgumentException if the vessel's speed is not greater than 0
     */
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
