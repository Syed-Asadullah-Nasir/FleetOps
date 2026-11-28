package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.Port;
import com.fleetops.service.voyage.DiversionOption.Kind;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Rule 7 and the fuel range (FR-79): options beyond the range stay listed but need an override, and with no
 * option in range only holding is recommended. The fuel settings are 1 t per NM and a 100 t reserve, so the
 * range is the fuel on board minus 100 t, in NM.
 */
@Tag("unit")
class DiversionAdvisorFuelTest extends DiversionAdvisorFixture {

    @Test
    void outsideAPortBeyondTheRangeIsListedAsNeedingAnOverride() {
        zones.add(RoutingServiceTest.strait());
        Port east = port(1, "East Harbour", p(2, 9));
        port(2, "West Harbour", p(2, 1));
        port(3, "South West", p(0.5, 0.5));
        vessel.setFuelCurrentT(170);

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(70.0, result.fuelRangeNm(), 1e-6);
        assertEquals(List.of("West Harbour", "South West", "PROCEED_THROUGH", "HOLD_HERE"), labels(result));
        assertEquals(DiversionCategory.RECOMMENDED, result.options().get(0).category());
        DiversionOption far = option(result, "South West");
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, far.category());
        assertTrue(far.overrideRequired());
        assertTrue(far.reason().contains("Beyond the fuel range"), far.reason());
    }

    @Test
    void outsideWithNoPortInRangeHoldIsRecommendedAndTheRangeIsShown() {
        zones.add(RoutingServiceTest.strait());
        Port east = port(1, "East Harbour", p(2, 9));
        port(2, "West Harbour", p(2, 1));
        vessel.setFuelCurrentT(130);

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(List.of("HOLD_HERE", "West Harbour", "PROCEED_THROUGH"), labels(result));
        assertEquals(DiversionCategory.RECOMMENDED, result.options().get(0).category());
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, option(result, "West Harbour").category());
        assertEquals(30.0, result.fuelRangeNm(), 1e-6);
        assertTrue(result.message().contains("fuel range of 30.0 NM"), result.message());
        assertTrue(result.message().contains("request assistance (refuelling)"), result.message());
    }

    @Test
    void insideFuelForTheDirectLineButNotForTheWayAfterTheExitLeg() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        Port northEast = port(2, "North East Corner", p(3.5, 3.5));
        vessel.setFuelCurrentT(200);

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        double straight = TEN_NM_FROM_EDGE.distanceNmTo(northEast.getLocation());
        DiversionOption corner = option(result, "North East Corner");
        assertTrue(straight < result.fuelRangeNm() && result.fuelRangeNm() < corner.totalNm(),
                "the straight line (" + straight + " NM) fits the range, the way after the exit leg ("
                        + corner.totalNm() + " NM) does not");
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, corner.category());
        assertTrue(corner.reason().contains("Beyond the fuel range"), corner.reason());
        DiversionOption first = result.options().get(0);
        assertEquals(Kind.EXIT_AND_HOLD, first.kind(), "the first ranked option within the fuel range is recommended");
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
    }

    @Test
    void insideAtSeaWithFuelOnBoardButNoOptionInRangeNothingIsRecommendedAndAssistanceIsAsked() {
        zones.add(WEST_ZONE);
        Port destination = port(1, "Zone Harbour", p(2, 2.55));
        port(2, "Outside Harbour", p(2, 3.5));
        vessel.setFuelCurrentT(105);

        DiversionRecommendation result = advisor.advise(underway(TEN_NM_FROM_EDGE, destination));

        assertTrue(result.recommended().isEmpty(), "a vessel cannot hold position inside a zone at sea: " + labels(result));
        assertEquals(5.0, result.fuelRangeNm(), 1e-6);
        assertTrue(result.message().contains("fuel range of 5.0 NM"), result.message());
        assertTrue(result.message().contains("request assistance"), result.message());
        result.options().forEach(o -> {
            assertEquals(DiversionCategory.NEEDS_OVERRIDE, o.category(), o.reason());
            assertTrue(o.overrideRequired());
        });
        assertEquals(List.of("EXIT_AND_HOLD", "Outside Harbour", "PROCEED_THROUGH"), labels(result),
                "every option stays listed");
    }
}
