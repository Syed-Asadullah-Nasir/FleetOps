package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Rules 3, 4 and 5: the start lies inside an active zone. */
class DiversionAdvisorInsideTest extends DiversionAdvisorFixture {

    @Test
    void rule3AnExitRouteToTheDestinationMeansNothingToChoose() {
        zones.add(RoutingServiceTest.strait());
        Port west = port(1, "West Harbour", p(2, 1));

        DiversionRecommendation result = advisor.advise(underway(p(2, 4.6), west));

        assertEquals(Situation.EXIT_ROUTE_EXISTS, result.situation());
        assertEquals(List.of("EXIT_AND_HOLD", "HOLD_HERE"), labels(result),
                "the exit route is the main action; exiting to hold outside and holding here are listed too");
        assertTrue(result.recommended().isEmpty(), "none is recommended: the button requests the exit route");
        assertTrue(result.message().contains("Request an exit route"), result.message());
    }

    @Test
    void rule3APlannedVoyageFromTheCurrentPositionAlsoGetsTheExitRow() {
        zones.add(RoutingServiceTest.strait());
        Port west = port(1, "West Harbour", p(2, 1));
        vessel.setPosition(p(2, 4.6));
        Voyage planned = new Voyage(vessel, null, west, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        DiversionRecommendation result = advisor.advise(planned);

        assertEquals(Situation.EXIT_ROUTE_EXISTS, result.situation());
        DiversionOption exit = result.options().get(0);
        assertEquals(Kind.EXIT_AND_HOLD, exit.kind());
        assertTrue(exit.totalNm() > 0 && exit.insideZonesNm() > 0);
    }

    @Test
    void rule4TenNmToLeaveBeatsSeventeenNmToTheDestinationInTheSameZone() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        assertEquals(Situation.INSIDE_BLOCKED, result.situation());
        assertEquals(List.of("Outside Harbour", "EXIT_AND_HOLD", "Zone Harbour", "HOLD_HERE"), labels(result));
        DiversionOption outside = result.options().get(0);
        assertEquals(DiversionCategory.RECOMMENDED, outside.category());
        assertFalse(outside.overrideRequired());
        assertEquals(10.0, outside.insideZonesNm(), EDGE_NM);
        assertTrue(outside.route().getWaypoints().get(0).isExitLeg(), "the route starts with the exit leg");
        DiversionOption original = option(result, "Zone Harbour");
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, original.category());
        assertEquals(17.0, original.insideZonesNm(), EDGE_NM);
    }

    @Test
    void rule4ADestinationCloserThanTheExitWinsButNeedsAnOverride() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.2));
        port(2, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), destination));

        DiversionOption first = result.options().get(0);
        assertEquals("Zone Harbour", first.port().getName());
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertTrue(first.overrideRequired());
        assertTrue(first.reason().startsWith("Original destination, inside a restricted area"), first.reason());
        assertTrue(first.reason().contains("Needs an override"), first.reason());
        assertTrue(result.message().contains("It needs an override"), result.message());
    }

    @Test
    void rule4TheOriginalDestinationStaysACandidateAndItsReasonSaysSo() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        assertTrue(option(result, "Zone Harbour").reason().startsWith("Original destination"));
        assertTrue(option(result, "Outside Harbour").reason().startsWith("Port, outside every restricted area"),
                option(result, "Outside Harbour").reason());
    }

    @Test
    void rule4ADestinationInAnotherZoneIsReachedWithAnExitAndAnEntryLeg() {
        zones.add(WEST_ZONE);
        zones.add(EAST_ZONE);
        Port destination = port(1, "East Zone Harbour", p(2, 8.9));
        port(2, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        assertEquals(List.of("Outside Harbour", "EXIT_AND_HOLD", "East Zone Harbour", "HOLD_HERE"), labels(result));
        DiversionOption original = option(result, "East Zone Harbour");
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, original.category());
        assertTrue(original.overrideRequired());
        assertEquals(10.0 + 6.0, original.insideZonesNm(), 2 * EDGE_NM);
    }

    @Test
    void rule4WhenEveryPortIsInsideAZoneExitAndHoldIsRecommended() {
        zones.add(WEST_ZONE);
        zones.add(EAST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "East Zone Harbour", p(2, 8.5));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        DiversionOption first = result.options().get(0);
        assertEquals(Kind.EXIT_AND_HOLD, first.kind());
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertEquals(10.0, first.insideZonesNm(), EDGE_NM);
        assertTrue(first.reason().startsWith("Exit the restricted area and hold at the nearest safe point"), first.reason());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "Zone Harbour").category());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "East Zone Harbour").category());
    }

    @Test
    void rule4HoldingInsideComesLastAndIsMarkedDangerous() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        DiversionOption last = result.options().get(result.options().size() - 1);
        assertEquals(Kind.HOLD_HERE, last.kind());
        assertEquals(DiversionCategory.HOLD, last.category());
        assertTrue(last.reason().contains("dangerous"), last.reason());
    }

    @Test
    void rule4AVesselAtAPortInsideAZoneIsNotOfferedThatPortAtZeroNm() {
        zones.add(WEST_ZONE);
        Port here = port(1, "Zone Port", TEN_NM_FROM_EDGE);
        Port destination = port(2, "Zone Harbour", p(2, 2.55));
        port(3, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(here.getLocation(), destination));

        assertTrue(option(result, "Zone Port") == null, labels(result).toString());
        assertEquals("Outside Harbour", result.recommended().orElseThrow().port().getName());
    }

    @Test
    void rule4BeforeTheStartFromAPortExitAndHoldIsNotOffered() {
        zones.add(WEST_ZONE);
        Port origin = port(1, "Zone Origin", TEN_NM_FROM_EDGE);
        Port destination = port(2, "Zone Harbour", p(2, 2.55));
        port(3, "Outside Harbour", p(2, 3.5));
        Voyage planned = new Voyage(vessel, origin, destination, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        DiversionRecommendation result = advisor.advise(planned);

        assertEquals(List.of("Outside Harbour", "Zone Harbour", "HOLD_HERE"), labels(result),
                "the voyage departs from a port, so there is no exit leg from the vessel to sail and hold after");
    }

    @Test
    void rule4APlannedVoyageFromTheCurrentPositionInsideAZoneIsOfferedExitAndHold() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "Outside Harbour", p(2, 3.5));
        vessel.setPosition(TEN_NM_FROM_EDGE);
        Voyage planned = new Voyage(vessel, null, destination, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        DiversionRecommendation result = advisor.advise(planned);

        assertEquals(List.of("Outside Harbour", "EXIT_AND_HOLD", "Zone Harbour", "HOLD_HERE"), labels(result));
        DiversionOption exit = result.options().get(1);
        assertEquals(10.0, exit.totalNm(), EDGE_NM, "the total is the exit leg");
        assertEquals(10.0, exit.insideZonesNm(), EDGE_NM);
        assertTrue(exit.fuel().estimateT() > 0);
        assertTrue(exit.reason().contains("nothing else changes until you confirm"), exit.reason());
    }

    @Test
    void rule5WithoutSafeWaterThePortsAreRankedAndTheNearestIsRecommended() {
        zones.add(RoutingServiceTest.zone("Everywhere", -1, -1, 5, 11));
        Port destination = port(1, "East Harbour", p(2, 9));
        port(2, "West Harbour", p(2, 1));
        port(3, "South West", p(0.5, 0.5));

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), destination));

        assertEquals(Situation.NO_SAFE_WATER, result.situation());
        assertEquals(List.of("West Harbour", "South West", "East Harbour", "HOLD_HERE"), labels(result));
        DiversionOption first = result.options().get(0);
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertTrue(first.overrideRequired());
        assertTrue(first.reason().contains("no safe water"), first.reason());
        assertEquals(first.totalNm(), first.insideZonesNm(), 1e-6);
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "South West").category());
        assertTrue(result.message().contains("no safe water"), result.message());
    }
}
