package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The two actions the simulated clock takes as the system: arrival (FR-59) and out of fuel (FR-78). */
@Tag("unit")
class VoyageServiceClockActionsTest extends VoyageServiceFixture {

    private Voyage voyage;

    @BeforeEach
    void startAVoyage() {
        voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        published.clear();
    }

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    // --- arrival (FR-59) -----------------------------------------------------------------------------

    @Test
    void anArrivalCompletesTheVoyageAndMakesTheVesselIdle() {
        Voyage done = service.completeArrival(voyage.getVoyageId());

        assertEquals(VoyageStatus.COMPLETED, done.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
        assertEquals(VoyageEventType.COMPLETED, lastEvent(done).getEventType());
        assertEquals("Arrived at East Harbour", lastEvent(done).getNote());
        assertEquals(1, published.size());
        assertEquals(FleetEventType.VOYAGE_CHANGED, published.get(0).getType());
    }

    @Test
    void aDivertedVoyageCanArriveToo() {
        voyage.setStatus(VoyageStatus.DIVERTED);

        assertEquals(VoyageStatus.COMPLETED, service.completeArrival(voyage.getVoyageId()).getStatus());
    }

    @Test
    void onlyAVoyageUnderWayCanArrive() {
        service.hold(voyage.getVoyageId());
        assertField("status", () -> service.completeArrival(voyage.getVoyageId()));

        service.cancel(voyage.getVoyageId());
        assertField("status", () -> service.completeArrival(voyage.getVoyageId()));
        assertField("voyageId", () -> service.completeArrival(99));
    }

    @Test
    void aVesselUnderAssistanceKeepsThatStatusOnArrival() {
        vessel.setStatus(VesselStatus.UNDER_ASSISTANCE);

        service.completeArrival(voyage.getVoyageId());

        assertEquals(VesselStatus.UNDER_ASSISTANCE, vessel.getStatus());
    }

    // --- out of fuel (FR-78) -------------------------------------------------------------------------

    @Test
    void outOfFuelHoldsTheVoyageAndTheVessel() {
        Voyage held = service.holdOutOfFuel(voyage.getVoyageId());

        assertEquals(VoyageStatus.HELD, held.getStatus());
        assertFalse(held.getFuelSufficient());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
        assertEquals(VoyageEventType.HELD, lastEvent(held).getEventType());
        assertEquals("Out of fuel", lastEvent(held).getNote());
        assertEquals(FleetEventType.VOYAGE_CHANGED, published.get(0).getType());
    }

    @Test
    void anAlreadyHeldVoyageIsLeftAsItIs() {
        service.hold(voyage.getVoyageId());
        int events = voyage.getHistory().size();
        published.clear();

        service.holdOutOfFuel(voyage.getVoyageId());

        assertEquals(events, voyage.getHistory().size());
        assertTrue(published.isEmpty());
    }

    @Test
    void aFinishedVoyageCannotBeHeldForFuel() {
        service.completeArrival(voyage.getVoyageId());

        assertField("status", () -> service.holdOutOfFuel(voyage.getVoyageId()));
    }

    // --- who may do it -------------------------------------------------------------------------------

    @Test
    void theDispatcherIsRecordedAsTheOneWhoDidIt() {
        service.holdOutOfFuel(voyage.getVoyageId());

        assertSame(DISPATCHER, lastEvent(voyage).getPerformedBy());
    }

    @Test
    void anAdministratorOrAnOperatorCannotCallTheClockMethods() {
        int id = voyage.getVoyageId();
        for (com.fleetops.domain.model.User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);

            assertThrows(AccessDeniedException.class, () -> service.completeArrival(id));
            assertThrows(AccessDeniedException.class, () -> service.arriveIfAtDestination(id));
            assertThrows(AccessDeniedException.class, () -> service.holdOutOfFuel(id));
            assertThrows(AccessDeniedException.class, () -> service.holdAtSafePoint(id));
        }
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
    }

    @Test
    void withoutALoginNothingHappens() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.completeArrival(voyage.getVoyageId()));
        assertThrows(AuthenticationException.class, () -> service.holdOutOfFuel(voyage.getVoyageId()));
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
    }
}
