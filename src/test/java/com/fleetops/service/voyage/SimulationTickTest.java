package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.AlertService;
import com.fleetops.testsupport.MutableClock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One beat of the simulated clock: who moves, how far, arrival, and one transaction per vessel
 * (FR-57, FR-59, FR-70, FR-83). {@code tick()} is called directly and the {@link MutableClock} only moves
 * when a test moves it, so no real time passes.
 */
@Tag("unit")
class SimulationTickTest extends VoyageServiceFixture {

    /**
     * At the default speed one beat is ten simulated minutes; at 14 knots that is 14 / 6 NM. Positions move
     * on straight lines in latitude and longitude, which differ from the great circle by millimetres, hence
     * the tolerance of 0.0001 NM.
     */
    private static final double STEP_NM = 14.0 / 6;

    private SimulationService simulation;

    @BeforeEach
    void createTheClock() {
        simulation = new SimulationService(voyages, vessels, service, fuel, mock(AlertService.class), work, publisher, auth, clock);
    }

    /** A voyage under way along the given route, with the vessel at the first point. */
    private Voyage underWay(Vessel on, GeoPoint... route) {
        Voyage voyage = new Voyage(on, west, east, DISPATCHER, DEPARTURE);
        voyage = voyages.save(voyage);
        List<Waypoint> waypoints = new ArrayList<>();
        for (int i = 0; i < route.length; i++) {
            waypoints.add(new Waypoint(i, route[i], false));
        }
        voyage.setRoute(waypoints);
        voyage.setRouteStatus(RouteStatus.ROUTED);
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        on.setStatus(VesselStatus.ON_VOYAGE);
        on.moveTo(route[0], clock.localNow());
        on.setHeading(0);
        return voyage;
    }

    private Voyage westToEast() {
        return underWay(vessel, p(2, 1), p(2, 9));
    }

    private List<FleetEventType> publishedTypes() {
        return published.stream().map(FleetEvent::getType).toList();
    }

    // --- moving --------------------------------------------------------------------------------------

    @Test
    void aVesselUnderWayMovesBySpeedTimesTheSimulatedTimeOfOneBeat() {
        westToEast();
        clock.advance(Duration.ofSeconds(1));

        simulation.tick();

        assertEquals(STEP_NM, p(2, 1).distanceNmTo(vessel.getPosition()), 1e-4);
        assertEquals(RouteProgress.bearing(p(2, 1), p(2, 9)), vessel.getHeading(), 1e-9, "the bearing of the leg");
        assertEquals(90.0, vessel.getHeading(), 0.5, "roughly east (a great circle starts a little north of east)");
        assertEquals(clock.localNow(), vessel.getPositionUpdatedAt(), "stamped with the clock's time");
        assertEquals(List.of(FleetEventType.VESSEL_MOVED), publishedTypes());
        assertSame(vessel, published.get(0).getPayload());
        assertEquals(1, work.commits(), "one transaction for the one vessel");
    }

    @Test
    void eachBeatMovesTheVesselFurther() {
        westToEast();

        simulation.tick();
        simulation.tick();
        simulation.tick();

        assertEquals(3 * STEP_NM, p(2, 1).distanceNmTo(vessel.getPosition()), 1e-4);
    }

    @Test
    void aDivertedVoyageUnderWayMovesToo() {
        westToEast().setStatus(VoyageStatus.DIVERTED);

        simulation.tick();

        assertTrue(p(2, 1).distanceNmTo(vessel.getPosition()) > 2);
    }

    // --- who does not move (FR-70) -------------------------------------------------------------------

    private void assertDoesNotMove() {
        GeoPoint before = vessel.getPosition();
        simulation.tick();
        assertEquals(before, vessel.getPosition());
        assertTrue(published.isEmpty());
        assertEquals(0, work.commits());
    }

    @Test
    void aHeldVoyageWithAHeldVesselDoesNotMove() {
        westToEast().setStatus(VoyageStatus.HELD);
        vessel.setStatus(VesselStatus.HELD);

        assertDoesNotMove();
    }

    @Test
    void aVesselStillOnVoyageWhoseVoyageIsHeldDoesNotMove() {
        westToEast().setStatus(VoyageStatus.HELD);

        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
        assertDoesNotMove();
    }

    @Test
    void aHeldVoyageWithoutRouteDoesNotMove() {
        Voyage voyage = westToEast();
        voyage.setStatus(VoyageStatus.HELD);
        voyage.setRouteStatus(RouteStatus.NO_ROUTE);

        assertDoesNotMove();
    }

    @Test
    void aPlannedVoyageDoesNotMove() {
        westToEast().setStatus(VoyageStatus.PLANNED);

        assertDoesNotMove();
    }

    @Test
    void aVoyageWithoutRouteDoesNotMove() {
        westToEast().setRouteStatus(RouteStatus.NO_ROUTE);

        assertDoesNotMove();
    }

    @Test
    void retiredInvalidAndAssistedVesselsDoNotMove() {
        westToEast();
        for (VesselStatus status : List.of(VesselStatus.RETIRED, VesselStatus.POSITION_INVALID, VesselStatus.UNDER_ASSISTANCE,
                VesselStatus.IDLE, VesselStatus.HELD)) {
            vessel.setStatus(status);
            assertDoesNotMove();
        }
    }

    @Test
    void aVesselWithSpeedZeroDoesNotMove() {
        westToEast();
        vessel.setSpeedKnots(0);

        assertDoesNotMove();
    }

    @Test
    void onlyADispatchersClockMovesTheFleet() {
        westToEast();
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertDoesNotMove();

        when(auth.currentUser()).thenReturn(ADMIN);
        assertDoesNotMove();
    }

    @Test
    void nothingHappensWhileNobodyIsLoggedIn() {
        westToEast();
        when(auth.currentUser()).thenReturn(null);

        assertDoesNotMove();
    }

    // --- arrival (FR-59) -----------------------------------------------------------------------------

    @Test
    void reachingTheDestinationCompletesTheVoyageAndMakesTheVesselIdle() {
        Voyage voyage = underWay(vessel, p(2, 8.99), p(2, 9));

        simulation.tick();

        assertEquals(p(2, 9), vessel.getPosition());
        assertEquals(VoyageStatus.COMPLETED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
        VoyageEventType last = voyage.getHistory().get(voyage.getHistory().size() - 1).getEventType();
        assertEquals(VoyageEventType.COMPLETED, last);
        assertEquals(List.of(FleetEventType.VESSEL_MOVED, FleetEventType.VOYAGE_CHANGED), publishedTypes());
        assertEquals(1, work.commits(), "move and arrival in the same transaction");
    }

    @Test
    void anArrivedVesselDoesNotMoveAgain() {
        underWay(vessel, p(2, 8.99), p(2, 9));
        simulation.tick();
        published.clear();

        simulation.tick();

        assertEquals(p(2, 9), vessel.getPosition());
        assertTrue(published.isEmpty());
    }

    // --- one transaction per vessel (FR-83) ----------------------------------------------------------

    @Test
    void aConflictOnOneVesselSkipsOnlyThatVesselAndTheOthersStillMove() {
        Vessel other = new Vessel("V-2", "Borealis", "Tanker", 9000, 5000, 0.5, 14, p(1, 0.5));
        other.setVesselId(2);
        other.setFuelBurnPerNm(null);
        underWay(other, p(1, 0.5), p(1, 3.5));
        westToEast();
        when(vessels.save(argThat((Vessel v) -> v != null && v.getVesselId() == 2)))
                .thenThrow(new ConcurrentUpdateException("Vessel"));

        simulation.tick();

        assertEquals(STEP_NM, p(2, 1).distanceNmTo(vessel.getPosition()), 1e-4, "Aurora moved");
        assertEquals(List.of(vessel), published.stream().map(FleetEvent::getPayload).toList(),
                "only Aurora's move is announced");
        assertEquals(1, work.commits());
        assertEquals(1, work.rollbacks(), "Borealis' transaction was rolled back and skipped");
    }

    @Test
    void aSkippedVesselMovesAgainOnTheNextBeat() {
        Vessel other = new Vessel("V-2", "Borealis", "Tanker", 9000, 5000, 0.5, 14, p(1, 0.5));
        other.setVesselId(2);
        underWay(other, p(1, 0.5), p(1, 3.5));
        when(vessels.save(argThat((Vessel v) -> v != null && v.getVesselId() == 2)))
                .thenThrow(new ConcurrentUpdateException("Vessel"))
                .thenAnswer(call -> call.getArgument(0));
        simulation.tick();
        published.clear();

        simulation.tick();

        assertEquals(List.of(other), published.stream().map(FleetEvent::getPayload).toList());
    }

    @Test
    void eventsOfAVesselAreOnlyPublishedAfterItsOwnCommit() {
        Voyage voyage = underWay(vessel, p(2, 8.99), p(2, 9));
        when(voyages.save(argThat((Voyage v) -> v != null && v.getStatus() == VoyageStatus.COMPLETED)))
                .thenThrow(new ConcurrentUpdateException("Voyage"));

        simulation.tick();

        assertTrue(published.isEmpty(), "the arrival failed, so the move of the same transaction is not announced");
        assertEquals(1, work.rollbacks());
    }

    /** The V-47 case: diverted to the port it is already at, inside a zone, no route and no waypoints. */
    private Voyage atItsDestinationWithoutARoute(double northOfPortNm) {
        Voyage stuck = planWestToEast();
        service.start(stuck.getVoyageId());
        stuck.setStatus(VoyageStatus.DIVERTED);
        stuck.getRoute().clear();
        stuck.setRouteStatus(RouteStatus.NO_ROUTE);
        activeZones.add(RoutingServiceTest.zone("Zone around East Harbour", 1.5, 8.5, 2.5, 9.5));
        vessel.setPosition(new GeoPoint(east.getLocation().lat() + northOfPortNm / 60.0, east.getLocation().lng()));
        vessel.setStatus(VesselStatus.ON_VOYAGE);
        return stuck;
    }

    @Test
    void aVesselAlreadyAtItsDestinationArrivesBeforeAnyRouteOrZoneCheck() {
        Voyage stuck = atItsDestinationWithoutARoute(0.3);

        simulation.tick();

        assertEquals(VoyageStatus.COMPLETED, stuck.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus(), "the vessel is released");
    }

    @Test
    void aHeldVoyageWhoseVesselIsAtItsDestinationArrivesToo() {
        Voyage stuck = atItsDestinationWithoutARoute(0.0);
        stuck.setStatus(VoyageStatus.HELD);
        vessel.setStatus(VesselStatus.HELD);

        simulation.tick();

        assertEquals(VoyageStatus.COMPLETED, stuck.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void aVesselJustOutsideTheToleranceOfItsDestinationDoesNotArrive() {
        Voyage stuck = atItsDestinationWithoutARoute(0.6);

        simulation.tick();

        assertEquals(VoyageStatus.DIVERTED, stuck.getStatus());
    }

    @Test
    void aVoyageThatHasNotStartedNeverArrives() {
        Voyage planned = planWestToEast();
        vessel.setPosition(east.getLocation());

        simulation.tick();

        assertEquals(VoyageStatus.PLANNED, planned.getStatus());
    }
}
