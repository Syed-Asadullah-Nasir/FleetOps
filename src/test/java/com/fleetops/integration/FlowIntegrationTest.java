package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.voyage.DiversionCategory;
import com.fleetops.service.voyage.DiversionOption;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.SimulationService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The flows that matter, end to end on the real application and schema ({@link FleetWorld}): planning a voyage with
 * and without a route, the diversion options (FR-90), the FR-73 re-check after a zone is deleted, and the follow-up
 * of a help request from the Operator to the Dispatcher and back. Every step goes through the public services of a
 * real window, as the screens call them.
 */
@Tag("integration")
class FlowIntegrationTest {

    private FleetWorld world;
    private AppContext dina;

    @BeforeEach
    void setUp() throws Exception {
        world = FleetWorld.create();
        dina = world.open("dina");
    }

    @AfterEach
    void tearDown() {
        world.close();
    }

    private static <T> T only(List<T> items) {
        assertEquals(1, items.size(), items.toString());
        return items.get(0);
    }

    private Voyage stored(int voyageId) {
        return dina.voyages().listVoyages().stream().filter(v -> v.getVoyageId() == voyageId).findFirst().orElseThrow();
    }

    // --- FR-23 to FR-25, FR-34, FR-37, FR-57, FR-59 --------------------------------------------------------------

    @Test
    void aVoyageWithARouteIsPlannedStartedAndSailedByTheClockUntilItIsCompleted() {
        Vessel cygnus = world.vessel("MV-3");
        Port doha = world.port("DOH-1");

        Voyage planned = dina.voyages().planVoyage(cygnus.getVesselId(), 0, doha.getPortId(), FleetWorld.START);

        assertEquals(RouteStatus.ROUTED, planned.getRouteStatus());
        assertEquals(VoyageStatus.PLANNED, planned.getStatus());
        List<Waypoint> route = planned.getRoute();
        assertTrue(route.size() >= 2);
        assertTrue(route.get(0).getPoint().distanceNmTo(cygnus.getPosition()) < 0.01, "the route starts at the vessel");
        assertTrue(route.get(route.size() - 1).getPoint().distanceNmTo(doha.getLocation()) < 0.01, "and ends at Doha");
        double straight = cygnus.getPosition().distanceNmTo(doha.getLocation());
        assertTrue(planned.getDistanceNm() >= straight - 0.01, "never shorter than the straight line");
        assertTrue(planned.getDistanceNm() < straight * 1.5, "but not a long detour: " + planned.getDistanceNm());
        long expectedMinutes = Math.round(planned.getDistanceNm() / cygnus.getSpeedKnots() * 60);
        assertEquals(expectedMinutes, Duration.between(FleetWorld.START, planned.getEta()).toMinutes(), 1.0,
                "arrival = departure + distance / speed (FR-25)");
        assertTrue(planned.getFuelSufficient(), "7200 t is plenty for this short voyage (FR-34)");
        assertTrue(planned.getEstFuelT() > 0);
        assertTrue(dina.alerts().listAlerts(null, null, cygnus.getVesselId(), null).isEmpty(), "no alert for a good plan");

        dina.voyages().start(planned.getVoyageId());
        dina.simulation().setSpeed(SimulationService.MAX_SPEED);
        for (int beat = 0; beat < 30 && stored(planned.getVoyageId()).getStatus() != VoyageStatus.COMPLETED; beat++) {
            dina.simulation().tick();
        }

        assertEquals(VoyageStatus.COMPLETED, stored(planned.getVoyageId()).getStatus(), "FR-59");
        Vessel arrived = world.vessel("MV-3");
        assertEquals(VesselStatus.IDLE, arrived.getStatus());
        assertTrue(arrived.getPosition().distanceNmTo(doha.getLocation()) < 1.0, "the vessel is at Doha");
        assertTrue(arrived.getFuelCurrentT() < cygnus.getFuelCurrentT(), "the clock burned fuel (FR-57)");
    }

    // --- FR-26 to FR-28, FR-75, FR-81, FR-90 ---------------------------------------------------------------------

    @Test
    void aVoyageThroughTheBlockedStraitHasNoRouteACriticalAlertAndDiversionOptionsThatAvoidTheZone() {
        RestrictedArea zone = world.createHormuzZone();
        Vessel cygnus = world.vessel("MV-3");

        Voyage blocked = dina.voyages().planVoyage(cygnus.getVesselId(), 0, world.port("MCT-1").getPortId(),
                FleetWorld.START);

        assertEquals(RouteStatus.NO_ROUTE, blocked.getRouteStatus());
        assertTrue(blocked.getRoute().isEmpty(), "no route is drawn through the zone (FR-26)");
        assertTrue(blocked.getRouteMessage().contains("Blocked by an active restricted area"),
                "the cause is stated (FR-75): " + blocked.getRouteMessage());
        Alert alert = only(dina.alerts().listAlerts(AlertType.NO_ROUTE, null, cygnus.getVesselId(), null));
        assertEquals(AlertSeverity.CRITICAL, alert.getSeverity());
        assertEquals(blocked.getVoyageId(), alert.getVoyage().getVoyageId());
        assertThrows(ValidationException.class, () -> dina.voyages().start(blocked.getVoyageId()));

        DiversionRecommendation options = dina.voyages().recommendDiversion(blocked.getVoyageId());

        assertEquals(DiversionRecommendation.Situation.OUTSIDE_BLOCKED, options.situation());
        assertTrue(options.options().stream().anyMatch(o -> o.kind() == DiversionOption.Kind.HOLD_HERE),
                "holding is always offered (FR-27)");
        for (DiversionOption option : options.options()) {
            if (option.kind() == DiversionOption.Kind.PROCEED_THROUGH) {
                assertTrue(option.overrideRequired(), "proceeding through the zone is only an override (FR-29)");
                assertNotEquals(DiversionCategory.RECOMMENDED, option.category(), "and never recommended (FR-90)");
                continue;
            }
            assertFalse(dina.routing().entersActiveZone(option.route()), option + " must not enter the zone (FR-28)");
            if (option.kind() == DiversionOption.Kind.PORT) {
                assertNotEquals("MCT-1", option.port().getCode(), "the blocked destination is not a diversion port");
                assertNotEquals("SOH-1", option.port().getCode(), "nor a port behind the strait");
            }
        }
        DiversionOption best = options.recommended().orElseThrow();
        assertEquals(DiversionOption.Kind.PORT, best.kind());

        Voyage diverted = dina.voyages().divert(blocked.getVoyageId(), best.port().getPortId(), null);

        assertEquals(RouteStatus.ROUTED, diverted.getRouteStatus());
        assertEquals(best.port().getPortId(), diverted.getDestination().getPortId());
        for (Waypoint point : diverted.getRoute()) {
            assertFalse(zone.contains(point.getPoint()), "no waypoint inside the zone");
        }
        Alert resolved = only(dina.alerts().listAlerts(AlertType.NO_ROUTE, null, cygnus.getVesselId(), AlertStatus.RESOLVED));
        assertEquals(alert.getAlertId(), resolved.getAlertId(), "kept in the history (FR-81)");
        assertTrue(resolved.getResolutionNote().contains("auto-resolved"), resolved.getResolutionNote());
    }

    // --- FR-73 (delete), FR-20, FR-30 -----------------------------------------------------------------------------

    @Test
    void deletingTheZoneClearsTheAlertOfAHeldVoyageAndOffersARecalculationThatFindsTheRoute() {
        RestrictedArea zone = world.createHormuzZone();
        int cygnus = world.vessel("MV-3").getVesselId();
        int voyageId = dina.voyages().planVoyage(cygnus, 0, world.port("MCT-1").getPortId(), FleetWorld.START)
                .getVoyageId();
        dina.voyages().hold(voyageId);
        Alert open = only(dina.alerts().listAlerts(AlertType.NO_ROUTE, null, cygnus, null));

        world.open("ada").areas().delete(zone.getAreaId());

        Alert cleared = only(dina.alerts().listAlerts(AlertType.NO_ROUTE, null, cygnus, AlertStatus.RESOLVED));
        assertEquals(open.getAlertId(), cleared.getAlertId());
        assertTrue(cleared.getResolutionNote().contains("auto-resolved"), cleared.getResolutionNote());
        assertNull(cleared.getRestrictedArea(), "the alert stays in the history without its deleted area (FR-20)");
        Voyage stillHeld = stored(voyageId);
        assertEquals(VoyageStatus.HELD, stillHeld.getStatus(), "a held voyage is only offered a recalculation");
        assertTrue(dina.voyages().voyagesToRecheck().stream().anyMatch(v -> v.getVoyageId() == voyageId),
                "the Dispatcher is offered the recalculation (FR-73)");

        Voyage recalculated = dina.voyages().recalculate(voyageId);

        assertEquals(RouteStatus.ROUTED, recalculated.getRouteStatus());
        assertNotEquals(VoyageStatus.HELD, recalculated.getStatus(), "the voyage can go on");
        GeoPoint last = recalculated.getRoute().get(recalculated.getRoute().size() - 1).getPoint();
        assertTrue(last.distanceNmTo(world.port("MCT-1").getLocation()) < 0.01, "the route now reaches Muscat");
        assertFalse(dina.voyages().voyagesToRecheck().stream().anyMatch(v -> v.getVoyageId() == voyageId));
    }

    // --- FR-46, FR-47, FR-50, FR-51, FR-52, FR-54, FR-82 ----------------------------------------------------------

    private MapSnapshot.VesselState stateOnTheDispatchersMap(int vesselId) {
        return dina.map().snapshot().vessels().stream().filter(m -> m.vesselId() == vesselId).findFirst().orElseThrow()
                .state();
    }

    @Test
    void aHelpRequestIsAlertedRemindedAnsweredAndResolvedWithItsAlertsFollowingAndAFullHistory() {
        AppContext olga = world.open("olga");
        int cygnus = world.vessel("MV-3").getVesselId();
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(AssistanceType.TOWING);

        AssistanceRequest request = olga.incidents().requestAssistance(draft);

        Alert help = only(dina.alerts().listAlerts(AlertType.HELP_REQUEST, null, cygnus, null));
        assertEquals(AlertStatus.OPEN, help.getStatus(), "FR-47");
        assertEquals(MapSnapshot.VesselState.HELP_REQUESTED, stateOnTheDispatchersMap(cygnus), "FR-54");
        assertEquals(1, dina.incidents().countWaitingHelpRequests(), "FR-82 login notice");

        LocalDateTime createdAt = only(dina.incidents().listRequests(null, cygnus)).getCreatedAt();
        assertTrue(dina.alerts().remindUnansweredHelpRequests(createdAt.plusMinutes(15)).isEmpty(),
                "exactly 15 minutes is not yet too long");
        dina.alerts().remindUnansweredHelpRequests(createdAt.plusMinutes(16));
        Alert reminder = only(dina.alerts().listAlerts(AlertType.HELP_REQUEST_REMINDER, null, cygnus, null));
        assertEquals(AlertSeverity.CRITICAL, reminder.getSeverity(), "FR-82");

        AssistanceRequest seen = only(dina.incidents().listRequests(null, cygnus));
        dina.incidents().respondToRequest(request.getRequestId(), seen.getVersion(), "Tug on its way, ETA 40 minutes");

        assertEquals(AlertStatus.ACKNOWLEDGED, only(dina.alerts().listAlerts(AlertType.HELP_REQUEST, null, cygnus, null))
                .getStatus(), "answering acknowledges the help alert");
        assertTrue(dina.alerts().listAlerts(AlertType.HELP_REQUEST_REMINDER, null, cygnus, null).isEmpty(),
                "and ends the reminder");
        assertEquals(0, dina.incidents().countWaitingHelpRequests());
        AssistanceRequest mine = only(olga.incidents().myRequests());
        assertEquals("Tug on its way, ETA 40 minutes", mine.getResponse(), "the Operator sees the answer (FR-51)");
        assertEquals(IncidentStatus.ACKNOWLEDGED, mine.getStatus());

        dina.incidents().updateRequestStatus(request.getRequestId(), mine.getVersion(), IncidentStatus.RESOLVED);

        assertTrue(dina.alerts().listAlerts(AlertType.HELP_REQUEST, null, cygnus, null).isEmpty(), "help alert resolved");
        assertNotEquals(MapSnapshot.VesselState.HELP_REQUESTED, stateOnTheDispatchersMap(cygnus), "the marker clears");
        List<AuditLog> history = world.open("ada").audit().history(AuditEntityType.ASSISTANCE_REQUEST,
                request.getRequestId());
        assertTrue(history.stream().anyMatch(e -> "OPEN".equals(e.getOldValue()) && "ACKNOWLEDGED".equals(e.getNewValue())),
                "FR-52: " + history);
        assertTrue(history.stream().anyMatch(e -> "ACKNOWLEDGED".equals(e.getOldValue()) && "RESOLVED".equals(e.getNewValue())),
                "FR-52: " + history);
        assertTrue(history.stream().allMatch(e -> "dina".equals(e.getUser().getUsername())), "with the user (NFR-13)");
    }
}
