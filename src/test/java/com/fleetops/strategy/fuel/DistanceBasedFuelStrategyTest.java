package com.fleetops.strategy.fuel;

import static com.fleetops.strategy.fuel.FuelTestSupport.route;
import static com.fleetops.strategy.fuel.FuelTestSupport.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.strategy.route.RouteResult;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class DistanceBasedFuelStrategyTest {

    private final DistanceBasedFuelStrategy strategy = new DistanceBasedFuelStrategy(() -> 1.0);

    @Test
    void theEstimateIsDistanceTimesTheVesselsOwnBurnRate() {
        RouteResult route = route(2);

        assertEquals(route.getDistanceNm() * 0.4, strategy.estimateFuel(route, vessel(0.4, 14, 500)), 1e-9);
    }

    @Test
    void aVesselWithoutAnOwnRateUsesTheSystemDefault() {
        RouteResult route = route(2);

        assertEquals(route.getDistanceNm() * 1.0, strategy.estimateFuel(route, vessel(null, 14, 500)), 1e-9);
        assertEquals(route.getDistanceNm() * 2.5,
                new DistanceBasedFuelStrategy(() -> 2.5).estimateFuel(route, vessel(null, 14, 500)), 1e-9);
    }

    @Test
    void theDefaultIsOnlyAskedForWhenTheVesselHasNoOwnRate() {
        DistanceBasedFuelStrategy neverAsked = new DistanceBasedFuelStrategy(() -> {
            throw new AssertionError("the default must not be read");
        });

        assertEquals(route(1).getDistanceNm() * 0.4, neverAsked.estimateFuel(route(1), vessel(0.4, 14, 500)), 1e-9);
    }

    @Test
    void aRouteOfLengthZeroNeedsNoFuel() {
        RouteResult single = RouteResult.of(List.of(new GeoPoint(0, 50)), 0);

        assertEquals(0.0, strategy.estimateFuel(single, vessel(0.4, 14, 500)));
    }

    @Test
    void aBurnRateOfZeroIsAllowed() {
        assertEquals(0.0, strategy.estimateFuel(route(2), vessel(0.0, 14, 500)));
    }

    @Test
    void unusableBurnRatesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> strategy.estimateFuel(route(2), vessel(-0.1, 14, 500)));
        assertThrows(IllegalArgumentException.class, () -> strategy.estimateFuel(route(2), vessel(Double.NaN, 14, 500)));
        assertThrows(IllegalArgumentException.class,
                () -> new DistanceBasedFuelStrategy(() -> -1).estimateFuel(route(2), vessel(null, 14, 500)));
        assertThrows(IllegalArgumentException.class,
                () -> new DistanceBasedFuelStrategy(() -> Double.NaN).estimateFuel(route(2), vessel(null, 14, 500)));
    }

    @Test
    void aRouteThatWasNotFoundCannotBeEstimated() {
        assertThrows(IllegalArgumentException.class,
                () -> strategy.estimateFuel(RouteResult.notFound("blocked"), vessel(0.4, 14, 500)));
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> strategy.estimateFuel(null, vessel(0.4, 14, 500)));
        assertThrows(NullPointerException.class, () -> strategy.estimateFuel(route(1), null));
        assertThrows(NullPointerException.class, () -> new DistanceBasedFuelStrategy(null));
    }
}
