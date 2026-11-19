package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.alert.AlertService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Exit and hold: the exit leg alone, and the clock holds the voyage at the safe point (FR-68, FR-73, FR-79). */
class VoyageServiceExitAndHoldTest extends VoyageServiceFixture {

    private Voyage voyage;

    /** West Harbour to East Harbour under way; then the strait is blocked with the vessel inside it. */
    @BeforeEach
    void vesselInsideTheBlockedStrait() {
        voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(2, 5.3));
        blockStrait();
    }

    private boolean hasEvent(VoyageEventType type) {
        return voyage.getHistory().stream().map(VoyageEvent::getEventType).anyMatch(type::equals);
    }

    @Test
    void theRouteBecomesTheExitLegAloneAndStaysWithoutARouteToTheDestination() {
        int events = published.size();

        service.exitAndHold(voyage.getVoyageId(), null);

        assertEquals(2, voyage.getRoute().size());
        assertTrue(voyage.getRoute().stream().allMatch(Waypoint::isExitLeg));
        assertEquals(RoutingServiceTest.p(2, 5.3), voyage.getRoute().get(0).getPoint());
        assertFalse(RoutingServiceTest.strait().contains(voyage.getRoute().get(1).getPoint()), "it ends outside the zone");
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(east, voyage.getDestination());
        assertTrue(voyage.getRouteMessage().contains("holds there"), voyage.getRouteMessage());
        assertTrue(hasEvent(VoyageEventType.EXIT_ROUTE));
        verify(audit).record(eq(DISPATCHER), eq(AuditEntityType.VOYAGE), eq(voyage.getVoyageId()), eq("EXIT_AND_HOLD"));
        assertEquals(events + 1, published.size());
        assertEquals(FleetEventType.VOYAGE_CHANGED, published.get(published.size() - 1).getType());
    }

    @Test
    void aHeldVoyageSailsTheExitLeg() {
        service.hold(voyage.getVoyageId());

        service.exitAndHold(voyage.getVoyageId(), null);

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
    }

    @Test
    void theClockHoldsTheVoyageAtTheSafePointInsteadOfCompletingIt() {
        SimulationService simulation = new SimulationService(voyages, vessels, service, fuel, mock(AlertService.class), work,
                publisher, auth, clock);
        service.exitAndHold(voyage.getVoyageId(), null);

        for (int beat = 0; beat < 20 && voyage.getStatus() != VoyageStatus.HELD; beat++) {
            simulation.tick();
        }

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
        assertEquals(voyage.getRoute().get(1).getPoint(), vessel.getPosition(), "the vessel waits at the safe point");
        assertFalse(RoutingServiceTest.strait().contains(vessel.getPosition()));
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        assertTrue(voyage.getHistory().stream().anyMatch(e -> e.getEventType() == VoyageEventType.HELD
                && "Reached the safe point after the exit leg".equals(e.getNote())));
    }

    @Test
    void holdingAtTheSafePointTwiceChangesNothing() {
        service.exitAndHold(voyage.getVoyageId(), null);
        service.holdAtSafePoint(voyage.getVoyageId());
        long held = voyage.getHistory().stream().filter(e -> e.getEventType() == VoyageEventType.HELD).count();

        service.holdAtSafePoint(voyage.getVoyageId());

        assertEquals(held, voyage.getHistory().stream().filter(e -> e.getEventType() == VoyageEventType.HELD).count());
    }

    @Test
    void anExitLegTheFuelCannotCoverNeedsAWrittenReason() {
        vessel.setFuelCurrentT(105);

        assertEquals("reason", assertThrows(ValidationException.class,
                () -> service.exitAndHold(voyage.getVoyageId(), null)).getField());
        service.exitAndHold(voyage.getVoyageId(), "Drifting towards the patrol line, must leave");

        assertTrue(hasEvent(VoyageEventType.OVERRIDDEN));
        assertEquals("Drifting towards the patrol line, must leave", voyage.getOverrideReason());
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
    }

    @Test
    void aVesselOutsideEveryZoneOrAVoyageNotStartedFromAPortIsRejected() {
        vessel.setPosition(RoutingServiceTest.p(2, 2));
        assertEquals("vesselId", assertThrows(ValidationException.class,
                () -> service.exitAndHold(voyage.getVoyageId(), null)).getField());

        service.cancel(voyage.getVoyageId());
        Voyage planned = service.planVoyage(vessel.getVesselId(), southWest.getPortId(), west.getPortId(), DEPARTURE);
        assertEquals("status", assertThrows(ValidationException.class,
                () -> service.exitAndHold(planned.getVoyageId(), null)).getField());
    }

    /** A Planned voyage from the current position of a vessel inside the zone, as in the MV-15 Orca case. */
    private Voyage plannedFromInsideTheZone() {
        service.cancel(voyage.getVoyageId());
        Voyage planned = service.planVoyage(vessel.getVesselId(), 0, east.getPortId(), DEPARTURE);
        assertEquals(RouteStatus.NO_ROUTE, planned.getRouteStatus());
        assertEquals(VoyageStatus.PLANNED, planned.getStatus());
        return planned;
    }

    @Test
    void aPlannedVoyageFromTheVesselIsStartedForTheExitLegOnly() {
        vessel.setStatus(VesselStatus.IDLE);
        Voyage planned = plannedFromInsideTheZone();

        service.exitAndHold(planned.getVoyageId(), null);

        assertEquals(VoyageStatus.IN_TRANSIT, planned.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
        assertEquals(RouteStatus.NO_ROUTE, planned.getRouteStatus());
        assertTrue(planned.getRoute().stream().allMatch(Waypoint::isExitLeg));
        List<VoyageEventType> events = planned.getHistory().stream().map(VoyageEvent::getEventType).toList();
        assertTrue(events.indexOf(VoyageEventType.STARTED) < events.indexOf(VoyageEventType.EXIT_ROUTE), events.toString());
    }

    @Test
    void aHeldPlannedVoyageFromTheVesselIsStartedForTheExitLegToo() {
        Voyage planned = plannedFromInsideTheZone();
        service.hold(planned.getVoyageId());

        service.exitAndHold(planned.getVoyageId(), null);

        assertEquals(VoyageStatus.IN_TRANSIT, planned.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
    }

    @Test
    void theClockHoldsAPlannedVoyageAtTheSafePointAfterItsExitLeg() {
        SimulationService simulation = new SimulationService(voyages, vessels, service, fuel, mock(AlertService.class), work,
                publisher, auth, clock);
        Voyage planned = plannedFromInsideTheZone();
        service.exitAndHold(planned.getVoyageId(), null);

        for (int beat = 0; beat < 20 && planned.getStatus() != VoyageStatus.HELD; beat++) {
            simulation.tick();
        }

        assertEquals(VoyageStatus.HELD, planned.getStatus());
        assertFalse(RoutingServiceTest.strait().contains(vessel.getPosition()), "it waits outside the zone");
    }

    @Test
    void onlyDispatchersChooseExitAndHold() {
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertThrows(AccessDeniedException.class, () -> service.exitAndHold(voyage.getVoyageId(), null));
    }
}
