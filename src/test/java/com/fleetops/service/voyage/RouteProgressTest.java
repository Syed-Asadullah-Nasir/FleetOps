package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RouteProgressTest {

    /** West Harbour, the corridor corners and East Harbour of the two-basin map. */
    private static final List<GeoPoint> ROUTE = List.of(p(3.5, 1), p(2.2, 4), p(1.8, 6), p(0.5, 9));

    private static void assertNear(GeoPoint expected, GeoPoint actual) {
        assertEquals(expected.getLat(), actual.getLat(), 1e-9, "latitude of " + actual);
        assertEquals(expected.getLng(), actual.getLng(), 1e-9, "longitude of " + actual);
    }

    @Test
    void aShortStepStaysOnTheFirstLeg() {
        double firstLeg = ROUTE.get(0).distanceNmTo(ROUTE.get(1));

        RouteProgress.Step step = RouteProgress.advance(ROUTE, ROUTE.get(0), 0, firstLeg / 2);

        assertNear(p(2.85, 2.5), step.position());
        assertEquals(firstLeg / 2, step.distanceNm(), 1e-9);
        assertFalse(step.arrived());
        assertEquals(List.of(ROUTE.get(0), step.position()), step.path());
        assertEquals(List.of(step.position(), ROUTE.get(1), ROUTE.get(2), ROUTE.get(3)), step.remaining());
    }

    @Test
    void aLongStepTurnsAtTheCornersAndThePathFollowsThem() {
        double firstTwo = ROUTE.get(0).distanceNmTo(ROUTE.get(1)) + ROUTE.get(1).distanceNmTo(ROUTE.get(2));

        RouteProgress.Step step = RouteProgress.advance(ROUTE, ROUTE.get(0), 0, firstTwo + 1);

        assertEquals(List.of(ROUTE.get(0), ROUTE.get(1), ROUTE.get(2), step.position()), step.path());
        assertEquals(1.0, step.position().distanceNmTo(ROUTE.get(2)), 0.01);
        assertEquals(RouteProgress.bearing(ROUTE.get(2), ROUTE.get(3)), step.heading(), 1e-9);
    }

    @Test
    void stoppingExactlyOnACornerIsNotYetAnArrival() {
        double firstLeg = ROUTE.get(0).distanceNmTo(ROUTE.get(1));

        RouteProgress.Step step = RouteProgress.advance(ROUTE, ROUTE.get(0), 0, firstLeg);

        assertEquals(ROUTE.get(1), step.position());
        assertFalse(step.arrived());
        RouteProgress.Step next = RouteProgress.advance(ROUTE, step.position(), step.heading(), 5);
        assertTrue(next.position().distanceNmTo(ROUTE.get(1)) > 4.9, "from the corner it continues on the next leg");
    }

    @Test
    void aStepLongerThanTheRestStopsAtTheDestination() {
        RouteProgress.Step step = RouteProgress.advance(ROUTE, p(1.0, 7.85), 0, 10_000);

        assertEquals(ROUTE.get(3), step.position());
        assertTrue(step.arrived());
        assertEquals(p(1.0, 7.85).distanceNmTo(ROUTE.get(3)), step.distanceNm(), 1e-6, "only the rest of the route");
        assertEquals(List.of(ROUTE.get(3)), step.remaining());
    }

    @Test
    void theVesselContinuesFromTheLegItIsOn() {
        GeoPoint onSecondLeg = p(2.0, 5.0);

        RouteProgress.Step step = RouteProgress.advance(ROUTE, onSecondLeg, 0, 1);

        assertEquals(List.of(onSecondLeg, step.position()), step.path());
        assertEquals(RouteProgress.bearing(onSecondLeg, ROUTE.get(2)), step.heading(), 1e-9);
    }

    @Test
    void zeroDistanceKeepsPositionAndHeading() {
        RouteProgress.Step step = RouteProgress.advance(ROUTE, p(2.85, 2.5), 123.0, 0);

        assertEquals(p(2.85, 2.5), step.position());
        assertEquals(0, step.distanceNm());
        assertFalse(step.arrived());
    }

    @Test
    void aVesselAlreadyAtTheDestinationHasArrived() {
        assertTrue(RouteProgress.advance(ROUTE, ROUTE.get(3), 0, 0).arrived());
    }

    @Test
    void theBearingIsMeasuredClockwiseFromNorth() {
        assertEquals(0.0, RouteProgress.bearing(p(0, 0), p(1, 0)), 1e-9);
        assertEquals(90.0, RouteProgress.bearing(p(0, 0), p(0, 1)), 1e-9);
        assertEquals(180.0, RouteProgress.bearing(p(1, 0), p(0, 0)), 1e-9);
        assertEquals(270.0, RouteProgress.bearing(p(0, 1), p(0, 0)), 1e-9);
    }

    @Test
    void invalidInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> RouteProgress.advance(List.of(p(0, 0)), p(0, 0), 0, 1));
        assertThrows(IllegalArgumentException.class, () -> RouteProgress.advance(ROUTE, ROUTE.get(0), 0, -1));
        assertThrows(IllegalArgumentException.class, () -> RouteProgress.advance(ROUTE, ROUTE.get(0), 0, Double.NaN));
        assertThrows(NullPointerException.class, () -> RouteProgress.advance(null, ROUTE.get(0), 0, 1));
    }
}
