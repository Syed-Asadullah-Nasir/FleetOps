package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionOption.Kind;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Rules 1, 2 and 6: the start lies outside every active zone. */
@Tag("unit")
class DiversionAdvisorOutsideTest extends DiversionAdvisorFixture {

    private Port west;
    private Port northWest;
    private Port southWest;
    private Port east;

    @BeforeEach
    void setUpPorts() {
        west = port(1, "West Harbour", p(2, 1));
        northWest = port(2, "North West", p(3, 3.5));
        southWest = port(3, "South West", p(0.5, 0.5));
        east = port(4, "East Harbour", p(2, 9));
        port(5, "North East", p(3.5, 9.5));
        port(6, "Harbour in a zone", p(3.5, 0.5));
        zones.add(RoutingServiceTest.zone("Harbour zone", 3, 0.2, 3.8, 0.8));
    }

    @Test
    void aVesselAlreadyAtAPortIsNotOfferedThatPort() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(northWest.getLocation(), east));

        assertTrue(option(result, "North West") == null, labels(result).toString());
        assertTrue(result.options().stream().noneMatch(o -> o.kind() == Kind.PORT && o.totalNm() == 0.0));
        assertTrue(kinds(result).contains(Kind.STAY_AT_PORT), "a vessel at a port stays there: " + kinds(result));
        assertFalse(kinds(result).contains(Kind.HOLD_HERE), "Stay at port replaces Hold position");
        DiversionOption stay = result.options().stream().filter(o -> o.kind() == Kind.STAY_AT_PORT).findFirst().orElseThrow();
        assertEquals("North West", stay.port().getName());
    }

    @Test
    void aVesselAlreadyAtItsDestinationHasNothingToChoose() {
        DiversionRecommendation result = advisor.advise(underway(east.getLocation(), east));

        assertEquals(Situation.AT_DESTINATION, result.situation());
        assertTrue(result.options().isEmpty());
        assertEquals("Aurora is already at East Harbour.", result.message());
    }

    @Test
    void rule1ARouteToTheDestinationMeansNothingToChoose() {
        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(Situation.ROUTE_EXISTS, result.situation());
        assertTrue(result.options().isEmpty());
        assertTrue(result.message().contains("Recalculate"), result.message());
    }

    @Test
    void rule2TheNearestReachablePortIsRecommendedAndHoldIsAlwaysOffered() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(Situation.OUTSIDE_BLOCKED, result.situation());
        assertEquals(List.of("West Harbour", "North West", "South West", "PROCEED_THROUGH", "HOLD_HERE"), labels(result));
        DiversionOption through = result.options().get(3);
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, through.category(), "Dangerous, never recommended");
        assertTrue(through.overrideRequired());
        assertTrue(through.insideZonesNm() > 0);
        assertEquals(east, through.port());
        DiversionOption first = result.options().get(0);
        assertEquals(DiversionCategory.RECOMMENDED, first.category());
        assertTrue(first.reason().startsWith("Nearest reachable port"), first.reason());
        assertEquals(DiversionCategory.AVAILABLE, option(result, "North West").category());
        assertEquals(DiversionCategory.AVAILABLE, option(result, "South West").category());
        DiversionOption hold = result.options().get(4);
        assertEquals(DiversionCategory.HOLD, hold.category());
        assertTrue(hold.reason().contains("no fuel is used") && hold.reason().contains("FR-73"), hold.reason());
        assertEquals(0.0, hold.fuel().estimateT());
        assertTrue(result.message().contains("Recommended: West Harbour"), result.message());
    }

    @Test
    void rule2ThePortNearestTheOriginalDestinationSaysSo() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertTrue(option(result, "North West").reason().contains("nearest to East Harbour"), option(result, "North West").reason());
        assertTrue(!option(result, "West Harbour").reason().contains("nearest to"), option(result, "West Harbour").reason());
    }

    @Test
    void rule2EveryOptionShowsItsFuelSoAFarPortIsVisiblyCostly() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        for (DiversionOption o : result.options()) {
            assertEquals(o.totalNm() * FuelService.DEFAULT_BURN_PER_NM, o.fuel().estimateT(), 1e-6);
            assertEquals(FuelService.DEFAULT_RESERVE_T, o.fuel().reserveT());
            assertEquals(5000, o.fuel().onBoardT());
        }
        assertTrue(option(result, "South West").fuel().estimateT() > option(result, "West Harbour").fuel().estimateT());
        assertTrue(option(result, "West Harbour").reason().contains("t needed"), option(result, "West Harbour").reason());
    }

    @Test
    void rule2NoOptionEverEntersAZoneAndPortsInsideAZoneAreNotOffered() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        result.options().stream().filter(o -> o.kind() == Kind.PORT).forEach(this::assertNeverEntersAZone);
        assertNull(option(result, "Harbour in a zone"));
        assertNull(option(result, "North East"), "a port behind the blocked strait is not reachable");
    }

    @Test
    void rule2TheCurrentDestinationIsNotOffered() {
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertNull(option(result, "East Harbour"));
    }

    @Test
    void rule2BeforeTheStartTheOptionsStartAtThePlannedOriginWhichIsNotOffered() {
        zones.add(RoutingServiceTest.strait());
        Voyage planned = new Voyage(vessel, west, east, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        DiversionRecommendation result = advisor.advise(planned);

        assertNull(option(result, "West Harbour"));
        assertEquals(west.getLocation(), result.options().get(0).route().getPoints().get(0));
        assertEquals("South West", result.options().get(0).port().getName());
    }

    @Test
    void rule6NoReachablePortLeavesOnlyHoldWithTheCause() {
        ports.remove(west);
        ports.remove(northWest);
        ports.remove(southWest);
        zones.add(RoutingServiceTest.strait());

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(Situation.NOTHING_REACHABLE, result.situation());
        assertEquals(List.of(Kind.HOLD_HERE, Kind.PROCEED_THROUGH), kinds(result));
        assertEquals(DiversionCategory.RECOMMENDED, result.options().get(0).category());
        assertTrue(result.message().startsWith("No port can be reached"), result.message());
        assertTrue(result.message().contains(RoutingService.CAUSE_BLOCKED), result.message());
    }

    @Test
    void rule6NoFuelOnBoardLeavesOnlyHold() {
        zones.add(RoutingServiceTest.strait());
        vessel.setFuelCurrentT(0);

        DiversionRecommendation result = advisor.advise(underway(p(2, 2), east));

        assertEquals(Situation.NOTHING_REACHABLE, result.situation());
        assertEquals(List.of(Kind.HOLD_HERE, Kind.PROCEED_THROUGH), kinds(result));
        assertTrue(result.message().contains("no fuel on board"), result.message());
        assertNotNull(result.recommended().orElse(null));
    }
}
