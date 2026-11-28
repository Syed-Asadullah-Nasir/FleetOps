package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The map data of every role (FR-53 to FR-55, FR-60) and the colour states (FR-54, FR-67, FR-68). */
@Tag("unit")
class MapServiceTest {

    private static final NavigableArea WATER = new NavigableArea("Gulf",
            List.of(new GeoPoint(24, 51), new GeoPoint(24, 57), new GeoPoint(27, 57), new GeoPoint(27, 51)));
    /** A zone from (26, 56) to (26.5, 56.6). */
    private static final List<GeoPoint> ZONE_CORNERS = List.of(new GeoPoint(26, 56), new GeoPoint(26, 56.6),
            new GeoPoint(26.5, 56.6), new GeoPoint(26.5, 56));

    private final List<Vessel> fleet = new ArrayList<>();
    private final List<Voyage> active = new ArrayList<>();
    private final List<Alert> open = new ArrayList<>();
    private final List<AssistanceRequest> help = new ArrayList<>();
    private final List<RestrictedArea> zones = new ArrayList<>();
    private final List<RestrictedArea> allAreas = new ArrayList<>();
    private User dispatcher;
    private User operator;
    private AuthService auth;
    private VesselRepository vessels;
    private PortRepository ports;
    private MapService service;
    private Port muscat;

    @BeforeEach
    void setUp() {
        dispatcher = user(1, "dina", Role.DISPATCHER);
        operator = user(2, "omar", Role.VESSEL_OPERATOR);
        auth = mock(AuthService.class);
        vessels = mock(VesselRepository.class);
        ports = mock(PortRepository.class);
        RestrictedAreaRepository areas = mock(RestrictedAreaRepository.class);
        VoyageRepository voyages = mock(VoyageRepository.class);
        AlertRepository alerts = mock(AlertRepository.class);
        AssistanceRequestRepository requests = mock(AssistanceRequestRepository.class);
        when(auth.currentUser()).thenReturn(dispatcher);
        when(vessels.findAll()).thenReturn(fleet);
        when(ports.getNavigableArea()).thenReturn(WATER);
        muscat = new Port("MCT-1", "Muscat", null, new GeoPoint(24.5, 56.9));
        muscat.setPortId(7);
        Port closed = new Port("OLD-1", "Old Port", null, new GeoPoint(25, 52));
        closed.setPortId(8);
        closed.setActive(false);
        when(ports.findAll()).thenReturn(List.of(closed, muscat));
        when(areas.findActive()).thenReturn(zones);
        when(areas.findAll()).thenReturn(allAreas);
        when(voyages.findActive()).thenReturn(active);
        when(alerts.findOpen()).thenReturn(open);
        when(requests.findOpen()).thenReturn(help);
        service = new MapService(vessels, ports, areas, voyages, alerts, requests, auth);
    }

    private static User user(int id, String name, Role role) {
        User u = new User(name, "h", name, role);
        u.setUserId(id);
        return u;
    }

    private Vessel vessel(int id, double lat, double lng, double fuel) {
        Vessel v = new Vessel("MV-" + id, "Vessel " + id, "Oil", 9000, fuel, 0.5, 12, new GeoPoint(lat, lng));
        v.setVesselId(id);
        v.setHeading(90);
        fleet.add(v);
        return v;
    }

    private Voyage voyage(int id, Vessel vessel, RouteStatus routeStatus, Waypoint... route) {
        Voyage voyage = new Voyage(vessel, null, muscat, dispatcher, null);
        voyage.setVoyageId(id);
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        voyage.setRouteStatus(routeStatus);
        voyage.setRoute(new ArrayList<>(List.of(route)));
        active.add(voyage);
        return voyage;
    }

    private Alert alert(int id, AlertType type, AlertSeverity severity, Vessel vessel) {
        Alert alert = new Alert(type, severity, type.name(), vessel);
        alert.setAlertId(id);
        open.add(alert);
        return alert;
    }

    private RestrictedArea zone() {
        RestrictedArea zone = new RestrictedArea("Red Zone", "Strait", RiskLevel.HIGH, dispatcher, ZONE_CORNERS);
        zone.setAreaId(3);
        zones.add(zone);
        return zone;
    }

    @Test
    void aVesselWithinThePositionToleranceOfAPortIsAtThatPort() {
        vessel(1, 24.5 + 0.4 / 60, 56.9, 500);
        vessel(2, 24.5 + 0.6 / 60, 56.9, 500);

        MapSnapshot snapshot = service.snapshot();

        assertEquals("Muscat", snapshot.vessel(1).atPort().name(), "0.4 NM is within the default 0.5 NM");
        assertNull(snapshot.vessel(2).atPort(), "0.6 NM is at sea");
    }

    @Test
    void theMarkCarriesWhenThePositionLastChangedOrNullIfNever() {
        com.fleetops.domain.model.Vessel moved = vessel(1, 24.5, 56.9, 500);
        java.time.LocalDateTime at = java.time.LocalDateTime.of(2026, 11, 19, 8, 30);
        moved.moveTo(new GeoPoint(24.5, 56.9), at);
        vessel(2, 24.5, 56.9, 500);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(at, snapshot.vessel(1).positionUpdatedAt());
        assertNull(snapshot.vessel(2).positionUpdatedAt());
    }

    @Test
    void theConfiguredToleranceDecidesWhetherAVesselIsAtAPort() {
        SettingsRepository settings = mock(SettingsRepository.class);
        when(settings.get(PositionCheck.TOLERANCE_KEY)).thenReturn(new SystemSetting(PositionCheck.TOLERANCE_KEY, "2", null));
        MapService withTolerance = new MapService(vessels, ports, mock(RestrictedAreaRepository.class),
                mock(VoyageRepository.class), mock(AlertRepository.class), mock(AssistanceRequestRepository.class), auth,
                new PositionCheck(settings));
        vessel(1, 24.5 + 1.5 / 60, 56.9, 500);

        assertEquals("Muscat", withTolerance.snapshot().vessel(1).atPort().name());
    }

    /** Muscat plus Sohar (outside every zone) and Bandar (inside the Red Zone when it is active). */
    private void portsOutsideAndInsideTheZone() {
        Port sohar = new Port("SOH-1", "Sohar", null, new GeoPoint(24.72, 57.02));
        sohar.setPortId(9);
        Port bandar = new Port("BND-1", "Bandar", null, new GeoPoint(26.2, 56.3));
        bandar.setPortId(10);
        when(ports.findAll()).thenReturn(List.of(muscat, sohar, bandar));
    }

    @Test
    void aVesselWaitingAtAPortOutsideZonesForARouteIsSheltering() {
        portsOutsideAndInsideTheZone();
        voyage(1, vessel(1, 24.72, 57.02, 500), RouteStatus.NO_ROUTE);

        VesselMark mark = service.snapshot().vessel(1);

        assertEquals(VesselState.SHELTERING, mark.state());
        assertEquals("Sohar", mark.atPort().name());
        assertNull(mark.atPortZone());
        assertFalse(mark.lowFuel());
    }

    @Test
    void aVesselDockedAtAPortInsideAnActiveZoneIsBlockedAndKnowsTheZone() {
        portsOutsideAndInsideTheZone();
        zone();
        voyage(1, vessel(1, 26.2, 56.3, 500), RouteStatus.NO_ROUTE);

        VesselMark mark = service.snapshot().vessel(1);

        assertEquals(VesselState.ROUTE_BLOCKED, mark.state(), "FR-67 takes precedence over the marker colours");
        assertEquals("Bandar", mark.atPort().name());
        assertEquals("Red Zone", mark.atPortZone());
    }

    @Test
    void aLowFuelVesselInsideAZoneIsRedButCarriesTheDroplet() {
        zone();
        vessel(1, 26.1, 56.1, 0);

        VesselMark mark = service.snapshot().vessel(1);

        assertEquals(VesselState.ROUTE_BLOCKED, mark.state());
        assertTrue(mark.lowFuel());
    }

    @Test
    void aVesselAtItsDestinationPortIsNormalEvenWithoutARoute() {
        voyage(1, vessel(1, 24.5, 56.9, 500), RouteStatus.NO_ROUTE);

        VesselMark mark = service.snapshot().vessel(1);

        assertEquals(VesselState.NORMAL, mark.state());
        assertEquals("Muscat", mark.atPort().name());
    }

    @Test
    void nobodyLoggedInIsRefused() {
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, service::snapshot);
    }

    @Test
    void dispatcherSeesWaterActivePortsAndEveryVesselButRetiredOnes() {
        vessel(1, 25, 52, 500);
        vessel(2, 25, 53, 500).setStatus(VesselStatus.RETIRED);
        vessel(3, 25, 54, 500).setStatus(VesselStatus.POSITION_INVALID);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(WATER.getVertices(), snapshot.water());
        assertEquals(List.of("Muscat"), snapshot.ports().stream().map(MapSnapshot.PortMark::name).toList());
        assertEquals(List.of(1, 3), snapshot.vessels().stream().map(VesselMark::vesselId).toList());
    }

    @Test
    void noImportedWaterGivesAnEmptyOutline() {
        when(ports.getNavigableArea()).thenReturn(null);
        assertTrue(service.snapshot().water().isEmpty());
    }

    @Test
    void operatorSeesOnlyTheAssignedVesselAndItsVoyage() {
        Vessel own = vessel(1, 25, 52, 500);
        Vessel other = vessel(2, 25, 53, 500);
        voyage(10, own, RouteStatus.ROUTED, new Waypoint(0, own.getPosition(), false),
                new Waypoint(1, muscat.getLocation(), false));
        voyage(11, other, RouteStatus.ROUTED, new Waypoint(0, other.getPosition(), false),
                new Waypoint(1, muscat.getLocation(), false));
        alert(20, AlertType.LOW_FUEL, AlertSeverity.WARNING, other);
        when(auth.currentUser()).thenReturn(operator);
        when(vessels.findByOperator(2)).thenReturn(own);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(List.of(1), snapshot.vessels().stream().map(VesselMark::vesselId).toList());
        assertEquals(List.of(10), snapshot.routes().stream().map(RouteLine::voyageId).toList());
        assertTrue(snapshot.vessels().get(0).alerts().isEmpty());
        assertEquals(1, snapshot.ports().size(), "ports stay visible for orientation");
    }

    @Test
    void operatorWithoutVesselOrWithRetiredVesselSeesNoVessel() {
        vessel(1, 25, 52, 500);
        when(auth.currentUser()).thenReturn(operator);
        assertTrue(service.snapshot().vessels().isEmpty());

        Vessel retired = vessel(2, 25, 53, 500);
        retired.setStatus(VesselStatus.RETIRED);
        when(vessels.findByOperator(2)).thenReturn(retired);
        assertTrue(service.snapshot().vessels().isEmpty());
    }

    @Test
    void selectedVesselDetailsComeFromTheVesselAndItsVoyage() {
        Vessel v = vessel(1, 25, 52, 480);
        voyage(10, v, RouteStatus.ROUTED, new Waypoint(0, v.getPosition(), false),
                new Waypoint(1, muscat.getLocation(), false));
        vessel(2, 25, 53, 300);

        MapSnapshot snapshot = service.snapshot();
        VesselMark mark = snapshot.vessel(1);

        assertEquals(new GeoPoint(25, 52), mark.position());
        assertEquals(12, mark.speedKnots());
        assertEquals(90, mark.heading());
        assertEquals(480, mark.fuelT());
        assertEquals("Muscat", mark.destination());
        assertEquals(7, mark.destinationPortId());
        assertEquals(VoyageStatus.IN_TRANSIT, mark.voyageStatus());
        VesselMark idle = snapshot.vessel(2);
        assertNull(idle.destination());
        assertNull(idle.voyageStatus());
        assertNull(snapshot.routeOf(2));
    }

    @Test
    void normalVesselHasTheNormalState() {
        vessel(1, 25, 52, 500);
        assertEquals(VesselState.NORMAL, service.snapshot().vessel(1).state());
    }

    @Test
    void lowFuelAlertOrFailedFuelCheckOrEmptyTankGivesLowFuel() {
        Vessel byAlert = vessel(1, 25, 52, 500);
        alert(20, AlertType.LOW_FUEL, AlertSeverity.WARNING, byAlert);
        Vessel byCheck = vessel(2, 25, 53, 500);
        voyage(10, byCheck, RouteStatus.ROUTED, new Waypoint(0, byCheck.getPosition(), false),
                new Waypoint(1, muscat.getLocation(), false)).setFuelSufficient(false);
        vessel(3, 25, 54, 0);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(VesselState.LOW_FUEL, snapshot.vessel(1).state());
        assertEquals(VesselState.LOW_FUEL, snapshot.vessel(2).state());
        assertEquals(VesselState.LOW_FUEL, snapshot.vessel(3).state());
    }

    @Test
    void noRouteOrRouteAlertGivesRouteBlocked() {
        Vessel noRoute = vessel(1, 25, 52, 500);
        voyage(10, noRoute, RouteStatus.NO_ROUTE);
        Vessel conflict = vessel(2, 25, 53, 500);
        alert(20, AlertType.RESTRICTED_AREA_CONFLICT, AlertSeverity.WARNING, conflict);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(VesselState.ROUTE_BLOCKED, snapshot.vessel(1).state());
        assertEquals(VesselState.ROUTE_BLOCKED, snapshot.vessel(2).state());
        assertTrue(snapshot.routes().isEmpty(), "a voyage without waypoints has no line");
    }

    @Test
    void vesselInsideActiveZoneIsBlockedEvenWithoutAnAlert() {
        zone();
        vessel(1, 26.2, 56.3, 500);
        assertEquals(VesselState.ROUTE_BLOCKED, service.snapshot().vessel(1).state(), "FR-67");
    }

    @Test
    void helpRequestedWinsOverBlockedWhichWinsOverLowFuel() {
        zone();
        Vessel all = vessel(1, 26.2, 56.3, 0);
        help.add(new AssistanceRequest(all, null, operator, AssistanceType.TOWING));
        Vessel blockedAndLow = vessel(2, 26.3, 56.4, 0);
        Vessel reminder = vessel(3, 25, 52, 500);
        alert(21, AlertType.HELP_REQUEST_REMINDER, AlertSeverity.CRITICAL, reminder);

        MapSnapshot snapshot = service.snapshot();

        assertEquals(VesselState.HELP_REQUESTED, snapshot.vessel(1).state());
        assertEquals(VesselState.ROUTE_BLOCKED, snapshot.vessel(2).state());
        assertEquals(VesselState.HELP_REQUESTED, snapshot.vessel(3).state());
    }

    @Test
    void alertsAreListedMostSevereFirst() {
        Vessel v = vessel(1, 25, 52, 500);
        alert(20, AlertType.APPROACHING_RESTRICTED_AREA, AlertSeverity.WARNING, v);
        alert(21, AlertType.VESSEL_IN_RESTRICTED_AREA, AlertSeverity.CRITICAL, v);

        VesselMark mark = service.snapshot().vessel(1);

        assertEquals(2, mark.alerts().size());
        assertEquals(AlertType.VESSEL_IN_RESTRICTED_AREA, mark.worstAlert().type());
        assertEquals(VesselState.ROUTE_BLOCKED, mark.state());
    }

    @Test
    void routeKeepsItsExitLegAndDistance() {
        Vessel v = vessel(1, 26.2, 56.3, 500);
        Voyage voyage = voyage(10, v, RouteStatus.ROUTED,
                new Waypoint(0, v.getPosition(), true),
                new Waypoint(1, new GeoPoint(25.9, 56.3), true),
                new Waypoint(2, muscat.getLocation(), false));
        voyage.setDistanceNm(123.4);

        RouteLine line = service.snapshot().routeOf(1);

        assertEquals(3, line.points().size());
        assertEquals(2, line.exitLegPoints(), "FR-68");
        assertEquals(123.4, line.distanceNm());
    }

    @Test
    void routeWithoutStoredDistanceIsMeasured() {
        Vessel v = vessel(1, 25, 52, 500);
        voyage(10, v, RouteStatus.ROUTED, new Waypoint(0, new GeoPoint(25, 52), false),
                new Waypoint(1, new GeoPoint(26, 52), false));
        assertEquals(60.0, service.snapshot().routeOf(1).distanceNm(), 0.2);
    }

    @Test
    void onlyActiveZonesComeWithNameAndRiskLevel() {
        zone();
        MapSnapshot snapshot = service.snapshot();
        assertEquals(1, snapshot.zones().size());
        assertEquals("Red Zone", snapshot.zones().get(0).name());
        assertEquals(RiskLevel.HIGH, snapshot.zones().get(0).riskLevel());
        assertEquals(ZONE_CORNERS, snapshot.zones().get(0).corners());
    }

    @Test
    void snapshotsWithTheSameContentAreEqual() {
        vessel(1, 25, 52, 500);
        assertEquals(service.snapshot(), service.snapshot());
        assertEquals(MapSnapshot.empty(), new MapSnapshot(List.of(), List.of(), List.of(), List.of(), List.of()));
    }

    @Test
    void onlyTheAdministratorGetsTheInactiveAreas() {
        RestrictedArea active = zone();
        RestrictedArea inactive = new RestrictedArea("Patrol", null, RiskLevel.MEDIUM, dispatcher, ZONE_CORNERS);
        inactive.setAreaId(4);
        inactive.deactivate();
        allAreas.addAll(List.of(active, inactive));

        when(auth.currentUser()).thenReturn(user(9, "ada", Role.ADMINISTRATOR));
        MapSnapshot admin = service.snapshot();
        assertEquals(List.of(3), admin.zones().stream().map(MapSnapshot.ZoneShape::areaId).toList());
        assertEquals(List.of(4), admin.inactiveZones().stream().map(MapSnapshot.ZoneShape::areaId).toList());
        assertEquals("Patrol", admin.inactiveZones().get(0).name());

        for (User other : List.of(dispatcher, operator)) {
            when(auth.currentUser()).thenReturn(other);
            assertTrue(service.snapshot().inactiveZones().isEmpty());
            assertEquals(1, service.snapshot().zones().size());
        }
    }
}
