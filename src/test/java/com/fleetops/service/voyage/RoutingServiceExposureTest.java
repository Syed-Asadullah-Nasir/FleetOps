package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.DISPATCHER;
import static com.fleetops.service.voyage.RoutingServiceTest.EAST;
import static com.fleetops.service.voyage.RoutingServiceTest.WATER;
import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static com.fleetops.service.voyage.RoutingServiceTest.port;
import static com.fleetops.service.voyage.RoutingServiceTest.strait;
import static com.fleetops.service.voyage.RoutingServiceTest.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.strategy.route.RouteResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The RoutingService calls used for diversion options: least exposure, exit from a point, zone checks. */
@Tag("unit")
class RoutingServiceExposureTest {

    /** Tolerance for distances measured to an edge: the safe point lies 0.005 degrees beyond it. */
    private static final double EDGE_NM = 0.5;

    private AuthService auth;
    private RoutingService service;
    private final List<RestrictedArea> active = new ArrayList<>();

    @BeforeEach
    void setUp() {
        RestrictedAreaRepository areas = mock(RestrictedAreaRepository.class);
        PortRepository ports = mock(PortRepository.class);
        auth = mock(AuthService.class);
        service = new RoutingService(areas, ports, new PositionCheck(mock(SettingsRepository.class)), auth);
        when(auth.currentUser()).thenReturn(DISPATCHER);
        when(ports.getNavigableArea()).thenReturn(WATER);
        when(areas.findActive()).thenAnswer(call -> List.copyOf(active));
    }

    @Test
    void fromInsideAZoneTheLeastExposureRouteStartsWithTheExitLeg() {
        active.add(strait());
        GeoPoint inStrait = p(2, 5.3);

        RouteResult route = service.calculateLeastExposure(inStrait, EAST);

        assertEquals(inStrait, route.getPoints().get(0));
        assertEquals(EAST.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
        assertTrue(route.getWaypoints().get(0).isExitLeg());
        assertEquals(inStrait.distanceNmTo(p(2, 5.5)), service.insideZonesNm(route), EDGE_NM);
    }

    @Test
    void theMinimumExposureRouteCrossesAZoneAsLittleAsPossible() {
        active.add(strait());
        Port west = port("WEST", "West Harbour", p(2, 1));
        GeoPoint inEast = p(1, 8);

        RouteResult route = service.calculateMinExposure(inEast, west);

        assertEquals(inEast, route.getPoints().get(0));
        assertEquals(west.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
        assertTrue(service.insideZonesNm(route) > 0, "the strait has to be crossed");
        assertTrue(service.insideZonesNm(route) <= service.insideZonesNm(
                service.calculateIgnoringZones(inEast, west)) + 0.01, "no more than the shortest route ignoring zones");
    }

    @Test
    void theMinimumExposureRouteWithoutAnyZoneIsTheNormalRoute() {
        Port west = port("WEST", "West Harbour", p(2, 1));

        RouteResult route = service.calculateMinExposure(p(1, 8), west);

        assertEquals(0.0, service.insideZonesNm(route));
        assertEquals(service.calculate(p(1, 8), west).getDistanceNm(), route.getDistanceNm(), 1e-6);
    }

    @Test
    void theMinimumExposureRouteNeedsALoginAndWater() {
        Port west = port("WEST", "West Harbour", p(2, 1));
        when(auth.currentUser()).thenReturn(null);

        assertThrows(com.fleetops.exception.AuthenticationException.class, () -> service.calculateMinExposure(p(1, 8), west));
    }

    @Test
    void aPortInsideAZoneIsReachedWithAShortEntryLeg() {
        active.add(zone("Harbour zone", 1, 0.5, 3, 1.5));
        Port west = port("WEST", "West Harbour", p(2, 1));

        RouteResult route = service.calculateLeastExposure(p(2, 3), west);

        assertEquals(west.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
        assertEquals(p(2, 1).distanceNmTo(p(2, 1.5)), service.insideZonesNm(route), EDGE_NM);
    }

    @Test
    void withoutAWaterConnectionThereIsNoLeastExposureRoute() {
        Port onLand = port("LAND", "Inland", p(3, 5));

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class,
                () -> service.calculateLeastExposure(p(2, 2), onLand));

        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_NO_CONNECTION), e.getReason());
    }

    @Test
    void anExitFromAPositionInsideIsTheExitLegOnly() {
        active.add(strait());

        RouteResult inside = service.calculateExitFrom(p(2, 5.3), null);
        RouteResult outside = service.calculateExitFrom(p(2, 2), null);

        assertEquals(2, inside.getPoints().size());
        assertTrue(inside.getWaypoints().get(1).isExitLeg());
        assertFalse(active.get(0).contains(inside.getPoints().get(1)), "the exit leg ends outside the zone");
        assertEquals(List.of(p(2, 2)), outside.getPoints());
    }

    @Test
    void anExitWithoutAWayOutIsNoRoute() {
        active.add(zone("Everywhere", -1, -1, 5, 11));

        assertThrows(NoRouteAvailableException.class, () -> service.calculateExitFrom(p(2, 2), null));
    }

    @Test
    void positionsAreCheckedAgainstTheActiveZones() {
        active.add(strait());

        assertTrue(service.isInsideActiveZone(p(2, 5)));
        assertFalse(service.isInsideActiveZone(p(2, 2)));
    }

    @Test
    void aRouteClearOfTheZonesHasNothingInside() {
        active.add(strait());

        assertEquals(0.0, service.insideZonesNm(RouteResult.of(List.of(p(1, 1), p(1, 3)), 0)));
    }

    @Test
    void theExitLegDoesNotCountAsEnteringAZoneButAnEntryLegDoes() {
        active.add(strait());
        active.add(zone("Harbour zone", 1, 0.5, 3, 1.5));
        Port inZone = port("WEST", "West Harbour", p(2, 1));

        RouteResult exitToEast = service.calculateLeastExposure(p(2, 5.3), EAST);
        RouteResult intoTheHarbourZone = service.calculateLeastExposure(p(2, 3), inZone);

        assertFalse(service.entersActiveZone(exitToEast));
        assertTrue(service.entersActiveZone(intoTheHarbourZone));
    }

    @Test
    void nobodyLoggedInIsNotAuthenticated() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.calculateLeastExposure(p(2, 2), EAST));
        assertThrows(AuthenticationException.class, () -> service.calculateExitFrom(p(2, 2), null));
    }
}
