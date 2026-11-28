package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The start lies inside an active zone (FR-68, FR-69, FR-90): shelter ports, exiting to hold outside,
 * requesting the exit route and proceeding through. A vessel cannot hold position inside a zone at sea.
 */
@Tag("unit")
class DiversionAdvisorInsideTest extends DiversionAdvisorFixture {

    /** Inside {@link #WEST_ZONE}, about 29 NM from its east edge, like MV-4 Dragon in the Hormuz zone. */
    private static final GeoPoint LIKE_MV_4 = p(2, 3 - 0.485);

    /** A port inside the zone 14.4 NM from {@link #LIKE_MV_4}, like Bandar Abbas. */
    private static final GeoPoint LIKE_BANDAR_ABBAS = p(2, 3 - 0.485 - 0.24);

    private static Voyage planned(com.fleetops.domain.model.Vessel vessel, Port origin, Port destination) {
        return new Voyage(vessel, origin, destination, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));
    }

    private static DiversionOption of(DiversionRecommendation result, Kind kind) {
        return result.options().stream().filter(o -> o.kind() == kind).findFirst().orElse(null);
    }

    // --- the MV-4 case ---------------------------------------------------------------------------------

    @Test
    void aVesselInsideAZoneIsRecommendedTheShelterWithTheLeastDistanceInsideTheZone() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        DiversionOption shelter = result.options().get(0);
        assertEquals(Kind.PORT, shelter.kind());
        assertEquals("Bandar Abbas", shelter.port().getName());
        assertEquals(DiversionCategory.RECOMMENDED, shelter.category());
        assertEquals(14.4, shelter.totalNm(), EDGE_NM);
        assertEquals(14.4, shelter.insideZonesNm(), EDGE_NM);
        assertTrue(shelter.overrideRequired(), "the port lies inside the zone: a written reason (FR-29)");
        assertTrue(result.message().startsWith("Aurora is inside a restricted area"), result.message());
        assertTrue(result.message().contains("Recommended: Bandar Abbas"), result.message());
    }

    @Test
    void aVesselAtSeaInsideAZoneIsNeverOfferedHoldPosition() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        assertNull(of(result, Kind.HOLD_HERE), kinds(result).toString());
        assertNull(of(result, Kind.STAY_AT_PORT));
    }

    @Test
    void exitAndHoldIsListedWithTheHoldPointJustOutsideTheBoundary() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        DiversionOption exit = of(result, Kind.EXIT_AND_HOLD);
        assertNotNull(exit, kinds(result).toString());
        assertEquals(29.1, exit.insideZonesNm(), EDGE_NM, "the distance to the nearest edge");
        List<GeoPoint> points = exit.route().getPoints();
        GeoPoint holdPoint = points.get(points.size() - 1);
        assertFalse(WEST_ZONE.contains(holdPoint), "the hold point is outside the zone");
        assertTrue(exit.totalNm() - exit.insideZonesNm() < EDGE_NM + 0.1,
                "only the small margin lies outside: " + exit.totalNm() + " NM in total, " + exit.insideZonesNm() + " inside");
        assertTrue(exit.reason().contains("nothing else changes until you confirm"), exit.reason());
        assertNotEquals(DiversionCategory.RECOMMENDED, exit.category());
    }

    @Test
    void requestExitRouteIsListedWithItsNumbersButNeverRecommended() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        assertEquals(Situation.EXIT_ROUTE_EXISTS, result.situation());
        DiversionOption request = of(result, Kind.REQUEST_EXIT_ROUTE);
        assertNotNull(request, kinds(result).toString());
        assertEquals(destination, request.port());
        assertEquals(DiversionCategory.AVAILABLE, request.category());
        assertTrue(request.totalNm() > request.insideZonesNm() && request.insideZonesNm() > 0);
        assertTrue(request.fuel().estimateT() > 0);
        assertFalse(request.overrideRequired(), "FR-68 needs no written reason");
        assertEquals(1, result.options().stream().filter(o -> o.category() == DiversionCategory.RECOMMENDED).count());
        assertNotEquals(Kind.REQUEST_EXIT_ROUTE, result.recommended().orElseThrow().kind());
    }

    @Test
    void proceedThroughIsAlwaysOfferedAsADangerousOverrideAndNeverRecommended() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        DiversionOption through = of(result, Kind.PROCEED_THROUGH);
        assertNotNull(through, kinds(result).toString());
        assertEquals(destination, through.port());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, through.category());
        assertTrue(through.overrideRequired());
        assertTrue(through.insideZonesNm() > 0);
        assertTrue(through.reason().contains("written reason"), through.reason());
        assertNotEquals(Kind.PROCEED_THROUGH, result.recommended().orElseThrow().kind());
    }

    @Test
    void theTableIsOrderedRecommendedFirstThenByDistanceInsideThenTotalDistance() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);
        port(3, "Outside Harbour", p(2, 3.5));

        List<DiversionOption> options = advisor.advise(underway(LIKE_MV_4, destination)).options();

        assertEquals(DiversionCategory.RECOMMENDED, options.get(0).category());
        for (int i = 2; i < options.size(); i++) {
            DiversionOption before = options.get(i - 1);
            DiversionOption after = options.get(i);
            long insideBefore = Math.round(before.insideZonesNm() / 0.1);
            long insideAfter = Math.round(after.insideZonesNm() / 0.1);
            assertTrue(insideBefore < insideAfter || (insideBefore == insideAfter
                    && Math.round(before.totalNm() / 0.1) <= Math.round(after.totalNm() / 0.1)),
                    "row " + i + " " + after.kind() + " comes after " + before.kind() + " in the wrong order");
        }
    }

    @Test
    void whenExitingCostsLessInsideThanEveryPortExitAndHoldIsRecommended() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Far Zone Port", p(2, 1.2));

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        DiversionOption first = result.options().get(0);
        assertEquals(Kind.EXIT_AND_HOLD, first.kind());
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "Far Zone Port").category());
    }

    @Test
    void aTieBetweenAPortAndExitingGoesToThePort() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Edge Port", p(2, 3.005));

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        DiversionOption first = result.options().get(0);
        assertEquals(Kind.PORT, first.kind(), kinds(result).toString());
        assertEquals("Edge Port", first.port().getName());
        assertEquals(Kind.EXIT_AND_HOLD, result.options().get(1).kind());
    }

    @Test
    void theDestinationIsNotAShelterPortButIsReachedByTheRequestOrProceedingThrough() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        port(2, "Bandar Abbas", LIKE_BANDAR_ABBAS);

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        assertNull(option(result, "Asad Grand Port"));
        assertEquals(1, result.options().stream().filter(o -> o.kind() == Kind.PORT).count());
    }

    @Test
    void atMostTheBestFiveShelterPortsAreListed() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        int id = 2;
        for (GeoPoint at : List.of(p(0.5, 0.5), p(3.5, 0.5), p(3.5, 3.5), p(0.5, 3.5), p(3.8, 0.2), p(0.2, 3.8), p(2, 3.8))) {
            port(id, "Port " + id, at);
            id++;
        }

        DiversionRecommendation result = advisor.advise(underway(LIKE_MV_4, destination));

        assertEquals(5, result.options().stream().filter(o -> o.kind() == Kind.PORT).count(), kinds(result).toString());
    }

    // --- other starts inside a zone ----------------------------------------------------------------------

    @Test
    void anExitRouteToTheDestinationIsListedAndExitAndHoldIsTheRecommendedWhenNoPortIsNearer() {
        zones.add(RoutingServiceTest.strait());
        Port west = port(1, "West Harbour", p(2, 1));

        DiversionRecommendation result = advisor.advise(underway(p(2, 4.6), west));

        assertEquals(Situation.EXIT_ROUTE_EXISTS, result.situation());
        assertEquals(Kind.EXIT_AND_HOLD, result.options().get(0).kind());
        assertEquals(java.util.Set.of(Kind.EXIT_AND_HOLD, Kind.REQUEST_EXIT_ROUTE, Kind.PROCEED_THROUGH),
                new java.util.HashSet<>(result.options().stream().map(DiversionOption::kind).toList()));
        assertEquals(3, result.options().size());
        assertEquals(Kind.EXIT_AND_HOLD, result.recommended().orElseThrow().kind());
        assertTrue(result.message().contains("request it"), result.message());
    }

    @Test
    void aVesselDockedAtAPortInsideAZoneStaysAtPortInsteadOfHolding() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Asad Grand Port", p(2, 9));
        Port here = port(2, "Zone Port", LIKE_BANDAR_ABBAS);
        port(3, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(underway(here.getLocation(), destination));

        assertNull(option(result, "Zone Port"), "never the port it is already at: " + kinds(result));
        DiversionOption stay = of(result, Kind.STAY_AT_PORT);
        assertNotNull(stay, kinds(result).toString());
        assertEquals(here, stay.port());
        assertNull(of(result, Kind.HOLD_HERE));
        assertEquals(DiversionCategory.HOLD, stay.category());
        assertEquals(result.options().get(result.options().size() - 1), stay, "it comes last");
        assertNotNull(of(result, Kind.EXIT_AND_HOLD));
    }

    @Test
    void aVoyagePlannedFromAPortInsideAZoneCanBeHeldButHasNoExitLegFromTheVessel() {
        zones.add(WEST_ZONE);
        Port origin = port(1, "Zone Origin", TEN_NM_FROM_EDGE);
        Port destination = port(2, "Zone Harbour", p(2, 2.55));
        port(3, "Outside Harbour", p(2, 3.5));

        DiversionRecommendation result = advisor.advise(planned(vessel, origin, destination));

        assertEquals(List.of("Outside Harbour", "PROCEED_THROUGH", "HOLD_HERE"), labels(result));
        assertNull(of(result, Kind.EXIT_AND_HOLD), "the voyage departs from a port, not from the vessel");
        assertNull(of(result, Kind.REQUEST_EXIT_ROUTE));
    }

    @Test
    void aPlannedVoyageFromTheCurrentPositionInsideAZoneIsOfferedExitAndHold() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "Outside Harbour", p(2, 3.5));
        vessel.setPosition(TEN_NM_FROM_EDGE);

        DiversionRecommendation result = advisor.advise(planned(vessel, null, destination));

        assertEquals(List.of("EXIT_AND_HOLD", "Outside Harbour", "PROCEED_THROUGH"), labels(result));
        DiversionOption exit = result.options().get(0);
        assertEquals(10.0, exit.totalNm(), EDGE_NM, "the total is the exit leg");
        assertEquals(10.0, exit.insideZonesNm(), EDGE_NM);
        assertTrue(exit.fuel().estimateT() > 0);
        assertTrue(exit.reason().contains("nothing else changes until you confirm"), exit.reason());
    }

    @Test
    void whenEveryPortIsInsideAZoneExitAndHoldIsRecommended() {
        zones.add(WEST_ZONE);
        zones.add(EAST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "East Zone Harbour", p(2, 8.5));

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        DiversionOption first = result.options().get(0);
        assertEquals(Kind.EXIT_AND_HOLD, first.kind());
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertEquals(10.0, first.insideZonesNm(), EDGE_NM);
        assertTrue(first.reason().startsWith("Exit the restricted area and hold"), first.reason());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "East Zone Harbour").category());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, of(result, Kind.PROCEED_THROUGH).category());
    }

    @Test
    void withoutSafeWaterThePortsAreRankedAndTheNearestIsRecommended() {
        zones.add(RoutingServiceTest.zone("Everywhere", -1, -1, 5, 11));
        Port destination = port(1, "East Harbour", p(2, 9));
        port(2, "West Harbour", p(2, 1));
        port(3, "South West", p(0.5, 0.5));

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), destination));

        assertEquals(Situation.NO_SAFE_WATER, result.situation());
        assertEquals(List.of("West Harbour", "South West", "PROCEED_THROUGH"), labels(result));
        DiversionOption first = result.options().get(0);
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertTrue(first.overrideRequired());
        assertTrue(first.reason().contains("no safe water"), first.reason());
        assertEquals(first.totalNm(), first.insideZonesNm(), 1e-6);
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "South West").category());
        assertTrue(result.message().contains("no safe water"), result.message());
    }

    private static void assertNotEquals(Object unexpected, Object actual) {
        org.junit.jupiter.api.Assertions.assertNotEquals(unexpected, actual);
    }
}
