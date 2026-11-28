package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Hold and override when no route is available (FR-27, FR-29, NFR-13). */
@Tag("unit")
class VoyageServiceHoldOverrideTest extends VoyageServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    // --- hold (FR-27) --------------------------------------------------------------------------------

    @Test
    void holdingStopsTheVoyageAndTheVessel() {
        Voyage voyage = planWestToEast();

        service.hold(voyage.getVoyageId());

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
        assertEquals(VoyageEventType.HELD, lastEvent(voyage).getEventType());
        assertSame(DISPATCHER, lastEvent(voyage).getPerformedBy());
        assertEquals(2, published.size());
    }

    @Test
    void aVoyageWithoutARouteCanBeHeld() {
        blockStrait();
        Voyage voyage = planWestToEast();

        service.hold(voyage.getVoyageId());

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
    }

    @Test
    void aVesselUnderAssistanceKeepsThatStatusWhenHeld() {
        Voyage voyage = planWestToEast();
        vessel.setStatus(VesselStatus.UNDER_ASSISTANCE);

        service.hold(voyage.getVoyageId());

        assertEquals(VesselStatus.UNDER_ASSISTANCE, vessel.getStatus());
    }

    @Test
    void aHeldOrFinishedVoyageCannotBeHeldAgain() {
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());
        assertField("status", () -> service.hold(voyage.getVoyageId()));

        service.cancel(voyage.getVoyageId());
        assertField("status", () -> service.hold(voyage.getVoyageId()));
    }

    @Test
    void aHeldVoyageCannotStart() {
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());

        assertField("status", () -> service.start(voyage.getVoyageId()));
    }

    // --- override (FR-29, NFR-13) --------------------------------------------------------------------

    @Test
    void anOverrideGivesARouteThroughTheBlockedAreaAndMarksTheVoyage() {
        blockStrait();
        Voyage voyage = planWestToEast();

        service.overrideRoute(voyage.getVoyageId(), "  Naval escort arranged  ");

        assertEquals(RouteStatus.OVERRIDDEN, voyage.getRouteStatus());
        assertEquals("Naval escort arranged", voyage.getOverrideReason());
        assertEquals(List.of(west.getLocation(), east.getLocation()), voyage.getRoute().stream().map(w -> w.getPoint()).toList());
        assertEquals(west.getLocation().distanceNmTo(east.getLocation()), voyage.getDistanceNm(), 1e-6);
        assertTrue(voyage.getFuelSufficient());
        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertEquals(2, published.size());
    }

    @Test
    void anOverrideRecordsTheDispatcherReasonAndTimeInHistoryAndAuditLog() {
        blockStrait();
        Voyage voyage = planWestToEast();

        service.overrideRoute(voyage.getVoyageId(), "Naval escort arranged");

        VoyageEvent event = lastEvent(voyage);
        assertEquals(VoyageEventType.OVERRIDDEN, event.getEventType());
        assertEquals("Naval escort arranged", event.getNote());
        assertSame(DISPATCHER, event.getPerformedBy());
        assertTrue(event.getEventTime() != null);
        verify(audit).record(DISPATCHER, AuditEntityType.VOYAGE, voyage.getVoyageId(), "OVERRIDE", "NO_ROUTE", "OVERRIDDEN");
    }

    @Test
    void anOverriddenVoyageCanStart() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.overrideRoute(voyage.getVoyageId(), "Escort");

        service.start(voyage.getVoyageId());

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
    }

    @Test
    void overridingAHeldVoyageThatHadStartedContinuesItFromTheVessel() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(2, 3));
        blockStrait();
        service.hold(voyage.getVoyageId());

        service.overrideRoute(voyage.getVoyageId(), "Escort");

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
        assertEquals(RoutingServiceTest.p(2, 3), voyage.getRoute().get(0).getPoint());
    }

    @Test
    void overridingAHeldVoyageThatHadNotStartedMakesItPlannedAgain() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());

        service.overrideRoute(voyage.getVoyageId(), "Escort");

        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
        assertEquals(west.getLocation(), voyage.getRoute().get(0).getPoint());
    }

    @Test
    void anOverrideNeedsAWrittenReason() {
        blockStrait();
        Voyage voyage = planWestToEast();

        assertField("reason", () -> service.overrideRoute(voyage.getVoyageId(), null));
        assertField("reason", () -> service.overrideRoute(voyage.getVoyageId(), "   "));
        assertField("reason", () -> service.overrideRoute(voyage.getVoyageId(), "x".repeat(256)));
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    @Test
    void anOverrideIsRejectedWhenEvenTheWaterHasNoConnection() {
        Voyage voyage = planWestToEast();
        Port inland = new Port("LAND", "Inland", null, RoutingServiceTest.p(3, 5));
        inland.setPortId(9);
        voyage.setDestination(inland);

        assertThrows(NoRouteAvailableException.class, () -> service.overrideRoute(voyage.getVoyageId(), "Escort"));
        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    @Test
    void finishedVoyagesCannotBeOverridden() {
        Voyage voyage = planWestToEast();
        service.cancel(voyage.getVoyageId());

        assertField("status", () -> service.overrideRoute(voyage.getVoyageId(), "Escort"));
    }

    @Test
    void onlyDispatchersHoldAndOverride() {
        Voyage voyage = planWestToEast();
        when(auth.currentUser()).thenReturn(ADMIN);

        assertThrows(AccessDeniedException.class, () -> service.hold(voyage.getVoyageId()));
        assertThrows(AccessDeniedException.class, () -> service.overrideRoute(voyage.getVoyageId(), "Escort"));
        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
    }
}
