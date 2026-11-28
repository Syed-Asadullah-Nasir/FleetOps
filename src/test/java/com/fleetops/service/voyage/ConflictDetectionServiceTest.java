package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.strategy.route.RouteResult;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * ConflictDetectionService with the real AlertService and RoutingService on the two-basin map of
 * {@link RoutingServiceTest} and in-memory repositories.
 */
@Tag("unit")
class ConflictDetectionServiceTest {

    private final List<Alert> storedAlerts = new ArrayList<>();
    private final List<AlertRule> storedRules = new ArrayList<>();
    private final List<RestrictedArea> activeZones = new ArrayList<>();
    private final List<Voyage> storedVoyages = new ArrayList<>();
    private Vessel vessel;
    private Port west;
    private Port east;
    private RestrictedArea reef;
    private RestrictedArea strait;
    private AuthService auth;
    private ConflictDetectionService service;
    private AlertService alertService;
    private PortRepository ports;

    @BeforeEach
    void setUp() {
        vessel = RoutingServiceTest.vessel(p(2, 1.2));
        vessel.setVesselId(1);
        west = RoutingServiceTest.port("WEST", "West Harbour", p(2, 1));
        west.setPortId(1);
        east = RoutingServiceTest.port("EAST", "East Harbour", p(2, 9));
        east.setPortId(2);
        reef = RoutingServiceTest.zone("Reef", 1, 1.5, 3, 2.5);
        reef.setAreaId(10);
        strait = RoutingServiceTest.strait();
        strait.setAreaId(11);

        AlertRepository alertRepository = mock(AlertRepository.class);
        SettingsRepository settings = mock(SettingsRepository.class);
        RestrictedAreaRepository areas = mock(RestrictedAreaRepository.class);
        ports = mock(PortRepository.class);
        VoyageRepository voyages = mock(VoyageRepository.class);
        VesselRepository vessels = mock(VesselRepository.class);
        UnitOfWork work = mock(UnitOfWork.class);
        auth = mock(AuthService.class);

        when(auth.currentUser()).thenReturn(RoutingServiceTest.DISPATCHER);
        when(work.inTransaction(any())).thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
        org.mockito.Mockito.doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(work).afterCommit(any());
        when(settings.getRules()).thenAnswer(call -> List.copyOf(storedRules));
        when(alertRepository.save(any(Alert.class))).thenAnswer(call -> {
            Alert alert = call.getArgument(0);
            if (alert.getAlertId() == 0) {
                alert.setAlertId(storedAlerts.size() + 1);
                storedAlerts.add(alert);
            }
            return alert;
        });
        when(alertRepository.findOpen()).thenAnswer(call -> storedAlerts.stream().filter(a -> a.getStatus() != AlertStatus.RESOLVED).toList());
        when(alertRepository.findByVessel(anyInt())).thenAnswer(call -> storedAlerts.stream()
                .filter(a -> a.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());
        when(areas.findActive()).thenAnswer(call -> List.copyOf(activeZones));
        when(ports.getNavigableArea()).thenReturn(RoutingServiceTest.WATER);
        when(voyages.findActive()).thenAnswer(call -> storedVoyages.stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED).toList());
        when(voyages.findByVessel(anyInt())).thenAnswer(call -> List.copyOf(storedVoyages));
        when(vessels.findAll()).thenAnswer(call -> List.of(vessel));

        alertService = new AlertService(alertRepository, settings, mock(AssistanceRequestRepository.class),
                mock(AuditService.class), work, new FleetEventPublisher(), auth);
        RoutingService routing = new RoutingService(areas, ports, new PositionCheck(settings), auth);
        service = new ConflictDetectionService(alertService, areas, voyages, vessels, routing,
                new DiversionAdvisor(routing, ports, new FuelService(settings, auth)));
    }

    /** A planned voyage West to East with the given route status and route. */
    private Voyage voyage(RouteStatus routeStatus, GeoPoint... route) {
        Voyage voyage = new Voyage(vessel, west, east, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 8, 0));
        voyage.setVoyageId(storedVoyages.size() + 5);
        voyage.setRouteStatus(routeStatus);
        List<Waypoint> waypoints = new ArrayList<>();
        for (int i = 0; i < route.length; i++) {
            waypoints.add(new Waypoint(i, route[i], false));
        }
        voyage.setRoute(waypoints);
        voyage.setFuelSufficient(true);
        storedVoyages.add(voyage);
        return voyage;
    }

    private List<Alert> open(AlertType type) {
        return storedAlerts.stream().filter(a -> a.getType() == type && a.getStatus() != AlertStatus.RESOLVED).toList();
    }

    private static void assertAutoResolved(Alert alert) {
        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, alert.getResolutionNote());
    }

    // --- no route (FR-26, FR-73) ---------------------------------------------------------------------

    @Test
    void aVoyageWithoutRouteGetsACriticalAlertWithTheCause() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);

        List<Alert> raised = service.checkVoyage(voyage);

        assertEquals(1, raised.size());
        Alert alert = raised.get(0);
        assertEquals(AlertType.NO_ROUTE, alert.getType());
        assertEquals(AlertSeverity.CRITICAL, alert.getSeverity());
        assertSame(voyage, alert.getVoyage());
        assertSame(vessel, alert.getVessel());
        assertTrue(alert.getMessage().contains(RoutingService.CAUSE_BLOCKED), alert.getMessage());
    }

    @Test
    void checkingAgainRaisesNoDuplicate() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);
        service.checkVoyage(voyage);

        assertTrue(service.checkVoyage(voyage).isEmpty());
        assertEquals(1, storedAlerts.size());
    }

    @Test
    void theNoRouteAlertIsResolvedOnceARouteIsPossibleAgain() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);
        Alert alert = service.checkVoyage(voyage).get(0);
        activeZones.clear();

        assertTrue(service.checkVoyage(voyage).isEmpty());

        assertAutoResolved(alert);
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus(), "the Dispatcher recalculates (FR-73)");
    }

    // --- the recommended option in the no-route alert (FR-26, FR-27, FR-79) ---------------------------

    @Test
    void theNoRouteAlertNamesTheRecommendedPortAndTheFuelRange() {
        Port southWest = RoutingServiceTest.port("SW", "South West", p(0.5, 0.5));
        southWest.setPortId(3);
        when(ports.findAll()).thenReturn(List.of(west, east, southWest));
        activeZones.add(strait);

        Alert alert = service.checkVoyage(voyage(RouteStatus.NO_ROUTE)).get(0);

        assertTrue(alert.getMessage().startsWith("No route available from West Harbour"), alert.getMessage());
        assertTrue(alert.getMessage().contains(RoutingService.CAUSE_BLOCKED), alert.getMessage());
        assertTrue(alert.getMessage().contains("Recommended: South West ("), alert.getMessage());
        assertTrue(alert.getMessage().endsWith(" Fuel range 9800.0 NM."), alert.getMessage());
    }

    @Test
    void withoutAReachablePortTheAlertRecommendsHolding() {
        when(ports.findAll()).thenReturn(List.of(west, east));
        activeZones.add(strait);

        Alert alert = service.checkVoyage(voyage(RouteStatus.NO_ROUTE)).get(0);

        assertTrue(alert.getMessage().contains("Recommended: hold position."), alert.getMessage());
    }

    @Test
    void aLongCauseIsShortenedSoTheRecommendationStaysWhole() {
        Port farAway = RoutingServiceTest.port("FAR", "Harbour " + "X".repeat(120), p(0.5, 0.5));
        farAway.setPortId(3);
        when(ports.findAll()).thenReturn(List.of(west, east, farAway));
        activeZones.add(strait);

        Alert alert = service.checkVoyage(voyage(RouteStatus.NO_ROUTE)).get(0);

        assertTrue(alert.getMessage().length() <= AlertService.MAX_TEXT_LENGTH, alert.getMessage().length() + " characters");
        assertTrue(alert.getMessage().contains("..."), alert.getMessage());
        assertTrue(alert.getMessage().contains("Recommended: " + farAway.getName() + " ("), alert.getMessage());
        assertTrue(alert.getMessage().endsWith(" NM."), alert.getMessage());
    }

    @Test
    void withNoOptionInRangeTheTextAsksForAssistanceAndGivesTheRange() {
        GeoPoint at = p(2, 2);
        DiversionOption hold = new DiversionOption(DiversionCategory.RECOMMENDED, DiversionOption.Kind.HOLD_HERE, null,
                RouteResult.of(List.of(at), 0), 0, new FuelCheck(0, 100, 130), false, "Hold position.");
        DiversionOption far = new DiversionOption(DiversionCategory.NEEDS_OVERRIDE, DiversionOption.Kind.PORT, west,
                RouteResult.of(List.of(at, west.getLocation()), 0), 0, new FuelCheck(60, 100, 130), true, "Too far.");
        DiversionRecommendation recommendation = new DiversionRecommendation(DiversionRecommendation.Situation.OUTSIDE_BLOCKED,
                List.of(hold, far), 30, "x");

        assertEquals("Recommended: hold position; no option is within the fuel range of 30.0 NM. Request assistance (refuelling).",
                ConflictDetectionService.recommendationText(recommendation));
    }

    @Test
    void aVesselAlreadyAtItsDestinationIsSaidSoInTheAlertText() {
        DiversionRecommendation recommendation = new DiversionRecommendation(DiversionRecommendation.Situation.AT_DESTINATION,
                List.of(), 30, "Aurora is already at West Harbour.");

        assertEquals("The vessel is already at its destination.", ConflictDetectionService.recommendationText(recommendation));
    }

    @Test
    void aRoutedVoyageHasNoNoRouteAlert() {
        assertTrue(service.checkVoyage(voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9))).isEmpty());
    }

    // --- fuel (FR-35) --------------------------------------------------------------------------------

    @Test
    void insufficientFuelRaisesALowFuelAlertWithTheShortfall() {
        Voyage voyage = voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9));
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(42.5);

        Alert alert = service.checkVoyage(voyage).get(0);

        assertEquals(AlertType.LOW_FUEL, alert.getType());
        assertEquals(AlertSeverity.WARNING, alert.getSeverity());
        assertEquals("Not enough fuel for voyage #5 to East Harbour: 42.5 t short.", alert.getMessage());
    }

    @Test
    void theLowFuelAlertIsResolvedWhenTheFuelIsEnough() {
        Voyage voyage = voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9));
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(10.0);
        Alert alert = service.checkVoyage(voyage).get(0);
        voyage.setFuelSufficient(true);

        service.checkVoyage(voyage);

        assertAutoResolved(alert);
    }

    /** The critical alert the clock raises when a vessel runs out of fuel (FR-78). */
    private Alert outOfFuelAlert(Voyage voyage) {
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.CRITICAL,
                ConflictDetectionService.OUT_OF_FUEL_PREFIX + "Aurora ran out of fuel.", vessel);
        alert.setVoyage(voyage);
        return alertService.raiseCritical(alert).orElseThrow();
    }

    @Test
    void enoughFuelAgainNeverResolvesTheOutOfFuelAlertWhileTheFuelIsZero() {
        Voyage voyage = voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9));
        vessel.setFuelCurrentT(0);
        Alert outOfFuel = outOfFuelAlert(voyage);
        voyage.setFuelSufficient(true);   // the voyage's fuel check says "enough" (for example a stale value)

        service.checkVoyage(voyage);
        service.onEvent(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage));

        assertEquals(AlertStatus.OPEN, outOfFuel.getStatus());
        assertEquals(AlertSeverity.CRITICAL, outOfFuel.getSeverity());
    }

    @Test
    void theOutOfFuelAlertIsResolvedOnceTheVesselHasFuelAgainButAWarningFollowsItsOwnRule() {
        Voyage voyage = voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9));
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(50.0);
        vessel.setFuelCurrentT(0);
        Alert warning = service.checkVoyage(voyage).get(0);
        Alert outOfFuel = outOfFuelAlert(voyage);

        vessel.setFuelCurrentT(20);   // refuelled, but still not enough for the voyage
        service.checkVoyage(voyage);

        assertAutoResolved(outOfFuel);
        assertEquals(AlertStatus.OPEN, warning.getStatus(), "the shortfall warning still holds");
    }

    // --- restricted-area conflict --------------------------------------------------------------------

    @Test
    void aRouteThroughAnActiveZoneIsAConflict() {
        activeZones.add(strait);
        Voyage overridden = voyage(RouteStatus.OVERRIDDEN, p(2, 1), p(2, 9));

        List<Alert> raised = service.checkVoyage(overridden);

        assertEquals(1, raised.size());
        assertEquals(AlertType.RESTRICTED_AREA_CONFLICT, raised.get(0).getType());
        assertSame(strait, raised.get(0).getRestrictedArea());
        assertTrue(raised.get(0).getMessage().contains("Strait block"));
    }

    @Test
    void theConflictIsResolvedWhenTheZoneIsDeactivated() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.OVERRIDDEN, p(2, 1), p(2, 9));
        Alert alert = service.checkVoyage(voyage).get(0);
        activeZones.clear();

        service.checkVoyage(voyage);

        assertAutoResolved(alert);
    }

    @Test
    void theConflictIsResolvedWhenTheZoneIsDeletedAndTheAlertLostItsArea() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.OVERRIDDEN, p(2, 1), p(2, 9));
        Alert alert = service.checkVoyage(voyage).get(0);
        activeZones.clear();
        alert.setRestrictedArea(null);   // what ON DELETE SET NULL does

        service.checkVoyage(voyage);

        assertAutoResolved(alert);
    }

    @Test
    void anExitLegInsideAZoneIsNoConflict() {
        activeZones.add(reef);
        Voyage voyage = voyage(RouteStatus.ROUTED);
        voyage.setRoute(new ArrayList<>(List.of(new Waypoint(0, p(2, 2), true), new Waypoint(1, p(2, 2.505), true),
                new Waypoint(2, p(2, 9), false))));

        assertTrue(service.checkVoyage(voyage).isEmpty());
    }

    @Test
    void aFinishedVoyageLosesAllItsVoyageAlerts() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.OVERRIDDEN, p(2, 1), p(2, 9));
        voyage.setFuelSufficient(false);
        voyage.setFuelShortfallT(5.0);
        List<Alert> raised = service.checkVoyage(voyage);
        assertEquals(2, raised.size());
        voyage.setStatus(VoyageStatus.CANCELLED);

        assertTrue(service.checkVoyage(voyage).isEmpty());

        raised.forEach(ConflictDetectionServiceTest::assertAutoResolved);
    }

    // --- vessel position (FR-38, FR-40, FR-67) -------------------------------------------------------

    @Test
    void aVesselInsideAZoneGetsACriticalAlertAndNoApproachingAlert() {
        activeZones.add(reef);
        vessel.setPosition(p(2, 2));

        List<Alert> raised = service.checkVessel(vessel);

        assertEquals(1, raised.size());
        assertEquals(AlertType.VESSEL_IN_RESTRICTED_AREA, raised.get(0).getType());
        assertEquals(AlertSeverity.CRITICAL, raised.get(0).getSeverity());
        assertSame(reef, raised.get(0).getRestrictedArea());
        assertTrue(open(AlertType.APPROACHING_RESTRICTED_AREA).isEmpty());
    }

    @Test
    void aVesselWithinTheApproachDistanceGetsAWarning() {
        activeZones.add(reef);
        vessel.setPosition(p(2, 1.45));   // about 3 NM west of the reef

        Alert alert = service.checkVessel(vessel).get(0);

        assertEquals(AlertType.APPROACHING_RESTRICTED_AREA, alert.getType());
        assertEquals(AlertSeverity.WARNING, alert.getSeverity());
        assertTrue(alert.getMessage().startsWith("Aurora is 3.0 NM from the restricted area Reef"), alert.getMessage());
    }

    @Test
    void aVesselFurtherAwayGetsNoAlertUnlessTheDistanceIsRaised() {
        activeZones.add(reef);
        vessel.setPosition(p(2, 1.3));   // about 12 NM away; default approach distance 5 NM

        assertTrue(service.checkVessel(vessel).isEmpty());

        storedRules.add(new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 12.5, true, AlertSeverity.WARNING, null));
        assertEquals(1, service.checkVessel(vessel).size());
    }

    @Test
    void movingInsideReplacesTheApproachingAlertAndLeavingResolvesBoth() {
        activeZones.add(reef);
        vessel.setPosition(p(2, 1.45));
        Alert approaching = service.checkVessel(vessel).get(0);

        vessel.setPosition(p(2, 2));
        Alert inside = service.checkVessel(vessel).get(0);
        assertAutoResolved(approaching);
        assertEquals(AlertStatus.OPEN, inside.getStatus());

        vessel.setPosition(p(0.5, 0.5));
        service.checkVessel(vessel);
        assertAutoResolved(inside);
    }

    @Test
    void positionAlertsNameTheActiveVoyage() {
        activeZones.add(reef);
        Voyage voyage = voyage(RouteStatus.ROUTED, p(2, 1), p(2, 9));
        vessel.setPosition(p(2, 2));

        assertSame(voyage, service.checkVessel(vessel).get(0).getVoyage());
    }

    @Test
    void aRetiredVesselLosesItsPositionAlerts() {
        activeZones.add(reef);
        vessel.setPosition(p(2, 2));
        Alert inside = service.checkVessel(vessel).get(0);
        vessel.setStatus(VesselStatus.RETIRED);

        assertTrue(service.checkVessel(vessel).isEmpty());

        assertAutoResolved(inside);
    }

    @Test
    void isInsideZoneLooksOnlyAtActiveZones() {
        assertFalse(service.isInsideZone(p(2, 2)));
        activeZones.add(reef);
        assertTrue(service.isInsideZone(p(2, 2)));
        assertFalse(service.isInsideZone(p(0.5, 0.5)));
    }

    // --- area change and events (FR-21, FR-73) -------------------------------------------------------

    @Test
    void anAreaChangeChecksAllVoyagesIncludingHeldOnesAndAllVessels() {
        Voyage held = voyage(RouteStatus.NO_ROUTE);
        held.setStatus(VoyageStatus.HELD);
        activeZones.add(strait);
        activeZones.add(reef);
        vessel.setPosition(p(2, 2));

        List<Alert> raised = service.checkAreaChange(strait);

        assertEquals(List.of(AlertType.NO_ROUTE, AlertType.VESSEL_IN_RESTRICTED_AREA),
                raised.stream().map(Alert::getType).toList());
    }

    @Test
    void eventsTriggerTheMatchingChecks() {
        activeZones.add(strait);
        activeZones.add(reef);
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);
        vessel.setPosition(p(2, 2));

        service.onEvent(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage));
        assertEquals(1, open(AlertType.NO_ROUTE).size());
        assertEquals(1, open(AlertType.VESSEL_IN_RESTRICTED_AREA).size());

        vessel.setPosition(p(0.5, 0.5));
        service.onEvent(new FleetEvent(FleetEventType.VESSEL_MOVED, vessel));
        assertTrue(open(AlertType.VESSEL_IN_RESTRICTED_AREA).isEmpty());

        activeZones.remove(strait);
        service.onEvent(new FleetEvent(FleetEventType.ZONE_CHANGED, strait));
        assertTrue(open(AlertType.NO_ROUTE).isEmpty());
    }

    @Test
    void otherEventsAreIgnoredAndFailuresDoNotEscape() {
        activeZones.add(strait);
        Voyage voyage = voyage(RouteStatus.NO_ROUTE);

        service.onEvent(new FleetEvent(FleetEventType.CHAT_MESSAGE, "hello"));
        assertTrue(storedAlerts.isEmpty());

        when(auth.currentUser()).thenReturn(null);
        assertDoesNotThrow(() -> service.onEvent(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage)));
        assertTrue(storedAlerts.isEmpty());
    }
}
