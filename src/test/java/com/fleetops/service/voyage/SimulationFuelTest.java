package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.AlertService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Fuel on the simulated clock (FR-35, FR-38, FR-57, FR-78). The default settings apply: 1 t/NM for a vessel
 * without its own rate and a 100 t reserve. One beat at 14 knots is 14 / 6 NM.
 */
@Tag("unit")
class SimulationFuelTest extends VoyageServiceFixture {

    private static final double STEP_NM = 14.0 / 6;

    private AlertService alerts;
    private SimulationService simulation;
    private Voyage voyage;

    @BeforeEach
    void createTheClockAndAVoyageUnderWay() {
        alerts = mock(AlertService.class);
        simulation = new SimulationService(voyages, vessels, service, fuel, alerts, work, publisher, auth, clock);
        voyage = voyages.save(new Voyage(vessel, west, east, DISPATCHER, DEPARTURE));
        List<Waypoint> route = new ArrayList<>(List.of(new Waypoint(0, p(2, 1), false), new Waypoint(1, p(2, 9), false)));
        voyage.setRoute(route);
        voyage.setRouteStatus(RouteStatus.ROUTED);
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        voyage.setFuelSufficient(true);
        vessel.setStatus(VesselStatus.ON_VOYAGE);
        vessel.moveTo(p(2, 1), clock.localNow());
    }

    private Alert raised(boolean critical) {
        ArgumentCaptor<Alert> alert = ArgumentCaptor.forClass(Alert.class);
        if (critical) {
            verify(alerts).raiseCritical(alert.capture());
        } else {
            verify(alerts).raise(alert.capture());
        }
        return alert.getValue();
    }

    // --- burning fuel (FR-57) ------------------------------------------------------------------------

    @Test
    void eachBeatBurnsTheDistanceTimesTheDefaultBurnRate() {
        simulation.tick();

        assertEquals(5000 - STEP_NM, vessel.getFuelCurrentT(), 1e-3);
    }

    @Test
    void aVesselWithItsOwnBurnRateBurnsThatRate() {
        vessel.setFuelBurnPerNm(0.5);

        simulation.tick();

        assertEquals(5000 - STEP_NM * 0.5, vessel.getFuelCurrentT(), 1e-3);
    }

    @Test
    void aBurnRateOfZeroNeverRunsOut() {
        vessel.setFuelBurnPerNm(0.0);
        vessel.setFuelCurrentT(0.001);

        simulation.tick();

        assertEquals(0.001, vessel.getFuelCurrentT(), 1e-9);
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
    }

    // --- low fuel for the rest of the route (FR-35, FR-38) -------------------------------------------

    @Test
    void enoughFuelRaisesNoAlertAndLeavesTheVoyageUntouched() {
        simulation.tick();

        verify(alerts, never()).raise(any());
        verify(alerts, never()).raiseCritical(any());
        assertTrue(voyage.getFuelSufficient());
    }

    @Test
    void tooLittleFuelForTheRestRaisesALowFuelAlertThroughTheAlertService() {
        vessel.setFuelCurrentT(500);   // about 478 NM left plus the 100 t reserve is more than 500 t

        simulation.tick();

        Alert alert = raised(false);
        assertEquals(AlertType.LOW_FUEL, alert.getType());
        assertSame(vessel, alert.getVessel());
        assertSame(voyage, alert.getVoyage());
        assertTrue(alert.getMessage().startsWith("Not enough fuel for the rest of voyage #" + voyage.getVoyageId()), alert.getMessage());
        assertFalse(voyage.getFuelSufficient());
        assertTrue(voyage.getFuelShortfallT() > 70, "shortfall " + voyage.getFuelShortfallT());
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus(), "it keeps sailing");
    }

    @Test
    void theVoyageIsOnlySavedWhenTheFuelCheckFlips() {
        vessel.setFuelCurrentT(500);
        simulation.tick();
        org.mockito.Mockito.clearInvocations(voyages);

        simulation.tick();

        verify(voyages, never()).save(any(Voyage.class));
        verify(alerts, times(2)).raise(any());   // the alert service keeps it to one open alert (FR-44)
    }

    // --- running out of fuel (FR-78) -----------------------------------------------------------------

    @Test
    void runningOutHalfwayStopsTheVesselWhereItRanOutHoldsTheVoyageAndRaisesACriticalAlert() {
        vessel.setFuelCurrentT(1.0);   // 1 NM at 1 t/NM, less than the 2.33 NM of a beat

        simulation.tick();

        assertEquals(1.0, p(2, 1).distanceNmTo(vessel.getPosition()), 1e-3);
        assertEquals(0.0, vessel.getFuelCurrentT());
        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
        assertFalse(voyage.getFuelSufficient());
        Alert alert = raised(true);
        assertEquals(AlertType.LOW_FUEL, alert.getType());
        assertEquals(AlertSeverity.CRITICAL, alert.getSeverity());
        assertTrue(alert.getMessage().startsWith(ConflictDetectionService.OUT_OF_FUEL_PREFIX), alert.getMessage());
        assertSame(voyage, alert.getVoyage());
        assertEquals(List.of(FleetEventType.VESSEL_MOVED, FleetEventType.VOYAGE_CHANGED),
                published.stream().map(FleetEvent::getType).toList());
        assertEquals(1, work.commits(), "move, hold and alert in one transaction");
    }

    @Test
    void aVesselThatStartsWithAnEmptyTankDoesNotMoveAndIsHeld() {
        vessel.setFuelCurrentT(0);

        simulation.tick();

        assertEquals(p(2, 1), vessel.getPosition());
        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        raised(true);
    }

    @Test
    void aHeldEmptyVesselStaysWhereItIsOnLaterBeats() {
        vessel.setFuelCurrentT(1.0);
        simulation.tick();
        GeoPoint stopped = vessel.getPosition();

        simulation.tick();
        simulation.tick();

        assertEquals(stopped, vessel.getPosition());
        verify(alerts, times(1)).raiseCritical(any());
    }

    @Test
    void fuelThatLastsExactlyToThePortIsAnArrivalNotAHold() {
        vessel.moveTo(p(2, 8.99), clock.localNow());
        double lastLeg = p(2, 8.99).distanceNmTo(p(2, 9));
        vessel.setFuelCurrentT(lastLeg);

        simulation.tick();

        assertEquals(VoyageStatus.COMPLETED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
        verify(alerts, never()).raiseCritical(any());
    }
}
