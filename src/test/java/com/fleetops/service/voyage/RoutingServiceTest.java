package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.strategy.route.RouteResult;
import com.fleetops.strategy.route.RouteStrategy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * RoutingService with the real strategies on two square basins joined by a corridor
 * (west basin lng 0-4, corridor lat 1.8-2.2 lng 4-6, east basin lng 6-10, lat 0-4).
 */
@Tag("unit")
class RoutingServiceTest {

    static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);

    static final NavigableArea WATER = new NavigableArea("Two basins", List.of(
            p(0, 0), p(4, 0), p(4, 4), p(2.2, 4), p(2.2, 6), p(4, 6),
            p(4, 10), p(0, 10), p(0, 6), p(1.8, 6), p(1.8, 4), p(0, 4)));

    static final Port WEST = port("WEST", "West Harbour", p(2, 1));
    static final Port EAST = port("EAST", "East Harbour", p(2, 9));

    private RestrictedAreaRepository areas;
    private PortRepository ports;
    private AuthService auth;
    private RoutingService service;
    private final List<RestrictedArea> active = new ArrayList<>();

    static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    static Port port(String code, String name, GeoPoint at) {
        return new Port(code, name, null, at);
    }

    static Vessel vessel(GeoPoint at) {
        return new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, at);
    }

    static RestrictedArea zone(String name, double south, double west, double north, double east) {
        return new RestrictedArea(name, null, RiskLevel.HIGH, DISPATCHER,
                List.of(p(south, west), p(north, west), p(north, east), p(south, east)));
    }

    /** A zone across the whole corridor, reaching over the land on both sides. */
    static RestrictedArea strait() {
        return zone("Strait block", 1.5, 4.5, 2.5, 5.5);
    }

    @BeforeEach
    void setUp() {
        areas = mock(RestrictedAreaRepository.class);
        ports = mock(PortRepository.class);
        auth = mock(AuthService.class);
        SettingsRepository settings = mock(SettingsRepository.class);
        service = new RoutingService(areas, ports, new PositionCheck(settings), auth);
        when(auth.currentUser()).thenReturn(DISPATCHER);
        when(ports.getNavigableArea()).thenReturn(WATER);
        when(areas.findActive()).thenAnswer(call -> List.copyOf(active));
    }

    // --- normal routes (FR-25) -----------------------------------------------------------------------

    @Test
    void aVesselIsRoutedFromItsCurrentPosition() {
        RouteResult route = service.calculate(vessel(p(3, 2)), EAST);

        assertEquals(p(3, 2), route.getPoints().get(0));
        assertEquals(EAST.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
        assertTrue(route.getDistanceNm() > p(3, 2).distanceNmTo(EAST.getLocation()));
    }

    @Test
    void portsAndPositionsCanBeTheOriginToo() {
        assertEquals(List.of(WEST.getLocation(), EAST.getLocation()), service.calculate(WEST, EAST).getPoints());
        assertEquals(List.of(p(2, 2), EAST.getLocation()), service.calculate(p(2, 2), EAST).getPoints());
    }

    @Test
    void theStrategyCanBeReplaced() {
        RouteResult fixed = RouteResult.of(List.of(WEST.getLocation(), EAST.getLocation()), 0);
        RouteStrategy stub = mock(RouteStrategy.class);
        when(stub.findRoute(any(), any(), any(), any())).thenReturn(fixed);

        service.setStrategy(stub);

        assertSame(fixed, service.calculate(WEST, EAST));
    }

    // --- no route and its cause (FR-26, FR-75) -------------------------------------------------------

    @Test
    void aBlockedStraitIsNoRouteCausedByARestrictedArea() {
        active.add(strait());

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class, () -> service.calculate(vessel(p(2, 1)), EAST));

        assertEquals("Aurora", e.getOrigin());
        assertEquals("East Harbour", e.getDestination());
        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_BLOCKED), e.getReason());
    }

    @Test
    void aDestinationInsideAZoneIsBlockedAndNamesTheZone() {
        active.add(zone("Harbour zone", 1.5, 8.5, 2.5, 9.5));

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class, () -> service.calculate(WEST, EAST));

        assertEquals("West Harbour", e.getOrigin());
        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_BLOCKED), e.getReason());
        assertTrue(e.getReason().contains("Harbour zone"), e.getReason());
    }

    @Test
    void aPointOnLandIsNoConnectionEvenWithoutZones() {
        Port inland = port("LAND", "Inland", p(3, 5));

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class, () -> service.calculate(WEST, inland));

        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_NO_CONNECTION), e.getReason());
    }

    @Test
    void aPointOnLandIsNoConnectionAlsoWhenZonesAreActive() {
        active.add(strait());

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class,
                () -> service.calculate(WEST, port("LAND", "Inland", p(3, 5))));

        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_NO_CONNECTION), e.getReason());
    }

    // --- override (FR-29) ----------------------------------------------------------------------------

    @Test
    void anOverrideRouteIgnoresTheRestrictedAreas() {
        active.add(strait());

        RouteResult route = service.calculateIgnoringZones(WEST.getLocation(), EAST);

        assertEquals(List.of(WEST.getLocation(), EAST.getLocation()), route.getPoints());
    }

    @Test
    void anOverrideRouteStillNeedsAWaterConnection() {
        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class,
                () -> service.calculateIgnoringZones(WEST.getLocation(), port("LAND", "Inland", p(3, 5))));

        assertTrue(e.getReason().startsWith(RoutingService.CAUSE_NO_CONNECTION), e.getReason());
    }

    // --- exit route (FR-68) --------------------------------------------------------------------------

    @Test
    void aVesselInsideAZoneGetsAnExitLegThenTheRoute() {
        active.add(zone("Reef", 1, 1.5, 3, 2.5));

        RouteResult route = service.calculateExit(vessel(p(2, 2.4)), EAST);

        assertTrue(route.getWaypoints().get(0).isExitLeg());
        assertTrue(route.getWaypoints().get(1).isExitLeg());
        assertFalse(route.getWaypoints().get(2).isExitLeg());
        assertEquals(EAST.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
    }

    @Test
    void withoutADestinationTheExitRouteIsOnlyTheExitLeg() {
        active.add(zone("Reef", 1, 1.5, 3, 2.5));

        RouteResult route = service.calculateExit(vessel(p(2, 2.4)), null);

        assertEquals(2, route.getPoints().size());
        assertTrue(route.getWaypoints().stream().allMatch(Waypoint::isExitLeg));
    }

    @Test
    void noExitPathIsNoRouteNamingTheVessel() {
        active.add(zone("Everything", -1, -1, 5, 11));

        NoRouteAvailableException e = assertThrows(NoRouteAvailableException.class, () -> service.calculateExit(vessel(p(2, 2)), EAST));

        assertEquals("Aurora", e.getOrigin());
        assertEquals("East Harbour", e.getDestination());
    }

    // --- position tolerance (FR-14) ------------------------------------------------------------------

    @Test
    void aVesselJustOutsideTheWaterWithinTheToleranceIsStillRouted() {
        GeoPoint justOutside = p(2, -0.003);   // about 0.18 NM west of the west coast; tolerance 0.5 NM

        RouteResult route = service.calculate(vessel(justOutside), EAST);

        assertEquals(justOutside, route.getPoints().get(0), "the route starts at the real position");
        assertTrue(WATER.contains(route.getPoints().get(1)), "and continues from a point in the water");
        assertTrue(justOutside.distanceNmTo(route.getPoints().get(1)) < 0.5);
        assertEquals(EAST.getLocation(), route.getPoints().get(route.getPoints().size() - 1));
    }

    @Test
    void aPortJustOutsideTheWaterWithinTheToleranceIsStillReached() {
        Port justOutside = port("EDGE", "Edge", p(2, 10.003));

        RouteResult route = service.calculate(WEST, justOutside);

        List<GeoPoint> points = route.getPoints();
        assertEquals(justOutside.getLocation(), points.get(points.size() - 1));
        assertTrue(WATER.contains(points.get(points.size() - 2)));
        assertNotEquals(points.get(points.size() - 2), points.get(points.size() - 1));
    }

    @Test
    void aPositionBeyondTheToleranceIsNoRoute() {
        assertThrows(NoRouteAvailableException.class, () -> service.calculate(vessel(p(2, -0.04)), EAST));
    }

    @Test
    void anExitRouteFromJustOutsideTheWaterKeepsTheExitLegMarked() {
        active.add(zone("Coast zone", 1, -1, 3, 0.5));
        GeoPoint justOutside = p(2, -0.003);

        RouteResult route = service.calculateExit(vessel(justOutside), EAST);

        assertEquals(justOutside, route.getPoints().get(0));
        assertTrue(route.getWaypoints().get(0).isExitLeg());
        assertTrue(route.getWaypoints().get(1).isExitLeg());
    }

    // --- preconditions -------------------------------------------------------------------------------

    @Test
    void withoutNavigableWaterThereIsAClearMessage() {
        when(ports.getNavigableArea()).thenReturn(null);

        ValidationException e = assertThrows(ValidationException.class, () -> service.calculate(WEST, EAST));

        assertTrue(e.getMessage().contains("import"), e.getMessage());
    }

    @Test
    void nobodyLoggedInIsNotAuthenticated() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.calculate(WEST, EAST));
        assertThrows(AuthenticationException.class, () -> service.calculateIgnoringZones(p(2, 1), EAST));
        assertThrows(AuthenticationException.class, () -> service.calculateExit(vessel(p(2, 1)), EAST));
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> service.calculate((Vessel) null, EAST));
        assertThrows(NullPointerException.class, () -> service.calculate(WEST, null));
        assertThrows(NullPointerException.class, () -> service.setStrategy(null));
        assertThrows(NullPointerException.class, () -> service.calculateExit(null, EAST));
    }
}
