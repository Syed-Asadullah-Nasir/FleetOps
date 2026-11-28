package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ConfirmationRequiredException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import com.fleetops.testsupport.MutableClock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Progress updates of the Vessel Operator (FR-58, FR-71, FR-80, FR-83, FR-85). A {@link MutableClock}
 * stands in for real time, so the elapsed-time check runs without waiting.
 */
@Tag("unit")
class VoyageServiceProgressTest extends VoyageServiceFixture {

    private Voyage voyage;

    @BeforeEach
    void startAVoyageAndLogInAsTheOperator() {
        voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPositionUpdatedAt(clock.localNow());
        published.clear();
        org.mockito.Mockito.clearInvocations(vessels);   // the start above saved the vessel
        when(auth.currentUser()).thenReturn(OPERATOR);
    }

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private List<FleetEventType> publishedTypes() {
        return published.stream().map(FleetEvent::getType).toList();
    }

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    // --- a normal update (FR-58) ---------------------------------------------------------------------

    @Test
    void aPlausibleUpdateIsSavedWithItsTimeAndAnnounced() {
        clock.advance(Duration.ofHours(1));   // 14 kn for an hour: up to 14 NM
        GeoPoint tenMilesEast = p(2, 2 + 10.0 / 60);

        Vessel saved = service.updateProgress(tenMilesEast, 12.5, 4800, null, false);

        assertSame(vessel, saved);
        assertEquals(tenMilesEast, vessel.getPosition());
        assertEquals(12.5, vessel.getSpeedKnots());
        assertEquals(4800, vessel.getFuelCurrentT());
        assertEquals(clock.localNow(), vessel.getPositionUpdatedAt());
        assertEquals(List.of(FleetEventType.VESSEL_MOVED), publishedTypes());
        assertSame(vessel, published.get(0).getPayload());
        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus(), "no status given, so unchanged");
    }

    // --- FR-80: no active voyage, and implausible jumps ----------------------------------------------

    @Test
    void anUpdateWithoutAnActiveVoyageIsRejected() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        service.cancel(voyage.getVoyageId());
        when(auth.currentUser()).thenReturn(OPERATOR);
        GeoPoint before = vessel.getPosition();

        assertField("voyage", () -> service.updateProgress(p(2, 2.1), 10, 4000, null, false));
        assertEquals(before, vessel.getPosition());
    }

    @Test
    void aJumpFartherThanTheSpeedAllowsNeedsConfirmationAndNothingIsSaved() {
        clock.advance(Duration.ofHours(1));
        GeoPoint before = vessel.getPosition();

        ConfirmationRequiredException e = assertThrows(ConfirmationRequiredException.class,
                () -> service.updateProgress(p(2, 3), 14, 4500, null, false));   // about 60 NM in an hour

        assertEquals(p(2, 2).distanceNmTo(p(2, 3)), e.getDistanceNm(), 1e-6);
        assertEquals(14.0, e.getLimitNm(), 1e-6);
        assertEquals(before, vessel.getPosition());
        assertEquals(5000, vessel.getFuelCurrentT());
        assertTrue(published.isEmpty());
        verify(vessels, never()).save(any());
    }

    @Test
    void aConfirmedJumpIsAccepted() {
        clock.advance(Duration.ofHours(1));

        service.updateProgress(p(2, 3), 14, 4500, null, true);

        assertEquals(p(2, 3), vessel.getPosition());
    }

    @Test
    void theLimitGrowsWithTheElapsedTime() {
        clock.advance(Duration.ofHours(5));   // 70 NM allowed

        service.updateProgress(p(2, 3), 14, 4500, null, false);

        assertEquals(p(2, 3), vessel.getPosition());
    }

    @Test
    void withoutAPreviousPositionTimeThereIsNothingToCompare() {
        vessel.setPositionUpdatedAt(null);

        service.updateProgress(p(2, 3.5), 14, 4500, null, false);

        assertEquals(p(2, 3.5), vessel.getPosition());
    }

    @Test
    void aMoveRightAfterThePreviousOneNeedsConfirmation() {
        assertThrows(ConfirmationRequiredException.class, () -> service.updateProgress(p(2, 2.01), 14, 4500, null, false));
        service.updateProgress(vessel.getPosition(), 0, 4500, null, false);   // staying put is fine
    }

    // --- FR-71 and NFR-09: input checks --------------------------------------------------------------

    @Test
    void aPositionOutsideTheNavigableWaterIsRejected() {
        clock.advance(Duration.ofDays(1));

        assertField("position", () -> service.updateProgress(p(3, 5), 14, 4500, null, true));
        assertField("position", () -> service.updateProgress(null, 14, 4500, null, false));
    }

    @Test
    void speedFuelAndStatusMustBeUsable() {
        assertField("speedKnots", () -> service.updateProgress(p(2, 2), -1, 4500, null, false));
        assertField("speedKnots", () -> service.updateProgress(p(2, 2), 1000, 4500, null, false));
        assertField("speedKnots", () -> service.updateProgress(p(2, 2), Double.NaN, 4500, null, false));
        assertField("fuelCurrentT", () -> service.updateProgress(p(2, 2), 10, -0.5, null, false));
        assertField("fuelCurrentT", () -> service.updateProgress(p(2, 2), 10, 9000.5, null, false));   // capacity 9000
        assertField("status", () -> service.updateProgress(p(2, 2), 10, 4500, VoyageStatus.COMPLETED, false));
        assertField("status", () -> service.updateProgress(p(2, 2), 10, 4500, VoyageStatus.PLANNED, false));
        assertEquals(5000, vessel.getFuelCurrentT());
    }

    // --- voyage status -------------------------------------------------------------------------------

    @Test
    void theOperatorCanHoldTheVoyageAndContinueItLater() {
        service.updateProgress(vessel.getPosition(), 0, 5000, VoyageStatus.HELD, false);

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
        assertEquals(VoyageEventType.HELD, lastEvent(voyage).getEventType());
        assertSame(OPERATOR, lastEvent(voyage).getPerformedBy());
        assertEquals(List.of(FleetEventType.VOYAGE_CHANGED, FleetEventType.VESSEL_MOVED), publishedTypes());

        service.updateProgress(vessel.getPosition(), 12, 5000, VoyageStatus.IN_TRANSIT, false);

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
    }

    @Test
    void aVoyageTheDispatcherHasNotStartedCannotBeSetInTransit() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        service.cancel(voyage.getVoyageId());
        Voyage planned = planWestToEast();
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertField("status", () -> service.updateProgress(vessel.getPosition(), 0, 5000, VoyageStatus.IN_TRANSIT, false));
        assertEquals(VoyageStatus.PLANNED, planned.getStatus());
    }

    @Test
    void aHeldVoyageWithoutARouteCannotBeContinuedByTheOperator() {
        service.updateProgress(vessel.getPosition(), 0, 5000, VoyageStatus.HELD, false);
        voyage.setRouteStatus(com.fleetops.domain.enums.RouteStatus.NO_ROUTE);

        assertField("status", () -> service.updateProgress(vessel.getPosition(), 0, 5000, VoyageStatus.IN_TRANSIT, false));
        assertEquals(VoyageStatus.HELD, voyage.getStatus());
    }

    // --- FR-85, NFR-11 and FR-83 ---------------------------------------------------------------------

    @Test
    void anOperatorWithoutAnActiveVesselGetsAClearMessage() {
        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(null);
        assertField("vessel", () -> service.updateProgress(p(2, 2), 10, 4500, null, false));

        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(vessel);
        vessel.setStatus(VesselStatus.RETIRED);
        ValidationException e = assertThrows(ValidationException.class, () -> service.updateProgress(p(2, 2), 10, 4500, null, false));
        assertTrue(e.getMessage().contains("retired"), e.getMessage());
    }

    @Test
    void onlyVesselOperatorsSendProgressUpdates() {
        for (var other : List.of(ADMIN, DISPATCHER)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.updateProgress(p(2, 2), 10, 4500, null, false));
        }
    }

    @Test
    void aClashWithTheClockAsksTheOperatorToReloadAndAnnouncesNothing() {
        clock.advance(Duration.ofHours(1));
        when(vessels.save(any(Vessel.class))).thenThrow(new ConcurrentUpdateException("Vessel"));

        assertThrows(ConcurrentUpdateException.class, () -> service.updateProgress(p(2, 2.1), 12, 4800, null, false));
        assertTrue(published.isEmpty());
    }
}
