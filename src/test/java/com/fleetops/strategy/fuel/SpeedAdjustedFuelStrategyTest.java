package com.fleetops.strategy.fuel;

import static com.fleetops.strategy.fuel.FuelTestSupport.route;
import static com.fleetops.strategy.fuel.FuelTestSupport.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.strategy.route.RouteResult;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SpeedAdjustedFuelStrategyTest {

    private final SpeedAdjustedFuelStrategy strategy = new SpeedAdjustedFuelStrategy(() -> 1.0);

    @Test
    void atTheReferenceSpeedTheEstimateEqualsTheDistanceBasedOne() {
        RouteResult route = route(2);
        DistanceBasedFuelStrategy plain = new DistanceBasedFuelStrategy(() -> 1.0);

        assertEquals(plain.estimateFuel(route, vessel(0.4, 14, 500)), strategy.estimateFuel(route, vessel(0.4, 14, 500)), 1e-9);
        assertEquals(1.0, strategy.speedFactor(vessel(0.4, SpeedAdjustedFuelStrategy.DEFAULT_REFERENCE_SPEED_KNOTS, 500)), 1e-12);
    }

    @Test
    void doublingTheSpeedQuadruplesTheFuelPerMile() {
        RouteResult route = route(2);

        assertEquals(4.0, strategy.speedFactor(vessel(0.4, 28, 500)), 1e-12);
        assertEquals(route.getDistanceNm() * 0.4 * 4, strategy.estimateFuel(route, vessel(0.4, 28, 500)), 1e-9);
    }

    @Test
    void aSlowerVesselBurnsLessPerMile() {
        assertTrue(strategy.estimateFuel(route(2), vessel(0.4, 7, 500)) < strategy.estimateFuel(route(2), vessel(0.4, 14, 500)));
        assertEquals(0.25, strategy.speedFactor(vessel(0.4, 7, 500)), 1e-12);
    }

    @Test
    void theReferenceSpeedCanBeChosen() {
        SpeedAdjustedFuelStrategy slowReference = new SpeedAdjustedFuelStrategy(() -> 1.0, 10);

        assertEquals(1.96, slowReference.speedFactor(vessel(0.4, 14, 500)), 1e-12);
    }

    @Test
    void theSystemDefaultIsUsedWhenTheVesselHasNoOwnRate() {
        RouteResult route = route(2);

        assertEquals(route.getDistanceNm() * 1.0, strategy.estimateFuel(route, vessel(null, 14, 500)), 1e-9);
    }

    @Test
    void invalidSettingsAndVesselsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new SpeedAdjustedFuelStrategy(() -> 1.0, 0));
        assertThrows(IllegalArgumentException.class, () -> new SpeedAdjustedFuelStrategy(() -> 1.0, -5));
        assertThrows(IllegalArgumentException.class, () -> new SpeedAdjustedFuelStrategy(() -> 1.0, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> strategy.estimateFuel(route(2), vessel(0.4, 0, 500)));
        assertThrows(IllegalArgumentException.class, () -> strategy.estimateFuel(route(2), vessel(-1.0, 14, 500)));
        assertThrows(IllegalArgumentException.class, () -> strategy.estimateFuel(RouteResult.notFound("x"), vessel(0.4, 14, 500)));
        assertThrows(NullPointerException.class, () -> new SpeedAdjustedFuelStrategy(null));
        assertThrows(NullPointerException.class, () -> strategy.estimateFuel(null, vessel(0.4, 14, 500)));
    }
}
