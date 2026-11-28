package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The divert list and diverting a voyage (FR-27, FR-28, FR-79). */
@Tag("unit")
class VoyageServiceDivertTest extends VoyageServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private static List<String> names(List<DivertOption> options) {
        return options.stream().map(o -> o.port().getName()).toList();
    }

    private static boolean hasEvent(Voyage voyage, VoyageEventType type) {
        return voyage.getHistory().stream().map(VoyageEvent::getEventType).anyMatch(type::equals);
    }

    // --- divert list (FR-28, FR-79) ------------------------------------------------------------------

    @Test
    void theListHoldsReachablePortsNearestFirstWithoutDestinationAndOrigin() {
        Voyage voyage = planWestToEast();

        List<DivertOption> options = service.divertOptions(voyage.getVoyageId());

        assertEquals(List.of("South West", "North East"), names(options));
        assertTrue(options.get(0).route().getDistanceNm() < options.get(1).route().getDistanceNm());
        assertEquals(west.getLocation(), options.get(0).route().getPoints().get(0), "from the planned origin");
    }

    @Test
    void portsBehindABlockedStraitAreNotListed() {
        blockStrait();
        Voyage voyage = planWestToEast();

        assertEquals(List.of("South West"), names(service.divertOptions(voyage.getVoyageId())));
    }

    @Test
    void portsTheFuelCannotReachAreListedButOnlySelectableThroughOverride() {
        vessel.setFuelCurrentT(300);
        Voyage voyage = planWestToEast();

        List<DivertOption> options = service.divertOptions(voyage.getVoyageId());

        assertTrue(options.get(0).selectableWithoutOverride(), "South West: about 95 NM plus the reserve");
        assertFalse(options.get(1).selectableWithoutOverride(), "North East: about 520 NM plus the reserve");
        assertTrue(options.get(1).fuel().shortfallT() > 0);
    }

    @Test
    void onceUnderwayTheListStartsAtTheVesselAndIncludesTheOldOrigin() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(1, 3));

        List<DivertOption> options = service.divertOptions(voyage.getVoyageId());

        assertTrue(names(options).contains("West Harbour"));
        assertTrue(options.stream().allMatch(o -> o.route().getPoints().get(0).equals(RoutingServiceTest.p(1, 3))));
    }

    @Test
    void inactivePortsAreNotListed() {
        Voyage voyage = planWestToEast();
        southWest.setActive(false);

        assertEquals(List.of("North East"), names(service.divertOptions(voyage.getVoyageId())));
    }

    // --- divert (FR-27, FR-28) -----------------------------------------------------------------------

    @Test
    void divertingGivesTheNewDestinationAndRoute() {
        blockStrait();
        Voyage voyage = planWestToEast();

        Voyage diverted = service.divert(voyage.getVoyageId(), southWest.getPortId(), null);

        assertSame(southWest, diverted.getDestination());
        assertEquals(VoyageStatus.DIVERTED, diverted.getStatus());
        assertEquals(RouteStatus.ROUTED, diverted.getRouteStatus());
        assertEquals(southWest.getLocation(), diverted.getRoute().get(diverted.getRoute().size() - 1).getPoint());
        assertEquals(west.getLocation().distanceNmTo(southWest.getLocation()), diverted.getDistanceNm(), 1e-6);
        assertTrue(diverted.getFuelSufficient());
        VoyageEvent event = diverted.getHistory().get(diverted.getHistory().size() - 1);
        assertEquals(VoyageEventType.DIVERTED, event.getEventType());
        assertEquals("Diverted to South West", event.getNote());
        assertEquals(2, published.size());
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    @Test
    void aDivertedVoyageCanStart() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.divert(voyage.getVoyageId(), southWest.getPortId(), null);

        service.start(voyage.getVoyageId());

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
    }

    @Test
    void aPortTheFuelCannotReachNeedsAnOverrideReason() {
        vessel.setFuelCurrentT(300);
        Voyage voyage = planWestToEast();

        ValidationException e = assertThrows(ValidationException.class,
                () -> service.divert(voyage.getVoyageId(), northEast.getPortId(), null));

        assertEquals("portId", e.getField());
        assertTrue(e.getMessage().contains("override"), e.getMessage());
        assertSame(east, voyage.getDestination());
    }

    @Test
    void withAReasonSuchAPortIsDivertedToAndTheOverrideIsAudited() {
        vessel.setFuelCurrentT(300);
        Voyage voyage = planWestToEast();

        Voyage diverted = service.divert(voyage.getVoyageId(), northEast.getPortId(), "Refuelling ship waiting");

        assertSame(northEast, diverted.getDestination());
        assertEquals(VoyageStatus.DIVERTED, diverted.getStatus());
        assertEquals(RouteStatus.OVERRIDDEN, diverted.getRouteStatus());
        assertEquals("Refuelling ship waiting", diverted.getOverrideReason());
        assertFalse(diverted.getFuelSufficient());
        assertTrue(hasEvent(diverted, VoyageEventType.DIVERTED));
        assertTrue(hasEvent(diverted, VoyageEventType.OVERRIDDEN));
        verify(audit).record(DISPATCHER, AuditEntityType.VOYAGE, voyage.getVoyageId(), "OVERRIDE", "ROUTED", "OVERRIDDEN");
    }

    @Test
    void aReasonIsIgnoredWhenTheFuelIsSufficient() {
        Voyage voyage = planWestToEast();

        Voyage diverted = service.divert(voyage.getVoyageId(), southWest.getPortId(), "Not needed");

        assertEquals(RouteStatus.ROUTED, diverted.getRouteStatus());
        assertNull(diverted.getOverrideReason());
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    @Test
    void aPortBehindABlockedStraitCannotBeChosen() {
        Voyage voyage = planWestToEast();
        blockStrait();

        assertThrows(NoRouteAvailableException.class, () -> service.divert(voyage.getVoyageId(), northEast.getPortId(), null));
        assertSame(east, voyage.getDestination());
        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
    }

    @Test
    void divertingAHeldVoyageLetsItContinue() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());

        service.divert(voyage.getVoyageId(), southWest.getPortId(), null);

        assertEquals(VoyageStatus.DIVERTED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void divertingAHeldVoyageUnderwayPutsTheVesselBackOnVoyageFromItsPosition() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(1, 3));
        blockStrait();
        service.hold(voyage.getVoyageId());

        service.divert(voyage.getVoyageId(), southWest.getPortId(), null);

        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
        assertEquals(RoutingServiceTest.p(1, 3), voyage.getRoute().get(0).getPoint());
    }

    @Test
    void unusableTargetsAreRejected() {
        Voyage voyage = planWestToEast();

        assertField("portId", () -> service.divert(voyage.getVoyageId(), east.getPortId(), null));
        assertField("portId", () -> service.divert(voyage.getVoyageId(), 99, null));
        southWest.setActive(false);
        assertField("portId", () -> service.divert(voyage.getVoyageId(), southWest.getPortId(), null));
        assertField("reason", () -> service.divert(voyage.getVoyageId(), northEast.getPortId(), "x".repeat(256)));
        assertField("voyageId", () -> service.divert(99, northEast.getPortId(), null));
        service.cancel(voyage.getVoyageId());
        assertField("status", () -> service.divert(voyage.getVoyageId(), northEast.getPortId(), null));
        assertField("status", () -> service.divertOptions(voyage.getVoyageId()));
    }

    @Test
    void onlyDispatchersDivert() {
        Voyage voyage = planWestToEast();
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertThrows(AccessDeniedException.class, () -> service.divertOptions(voyage.getVoyageId()));
        assertThrows(AccessDeniedException.class, () -> service.divert(voyage.getVoyageId(), southWest.getPortId(), null));
    }

    @Test
    void divertingToThePortTheVesselIsAlreadyAtIsRefused() {
        Voyage started = planWestToEast();
        service.start(started.getVoyageId());
        vessel.setPosition(southWest.getLocation());

        ValidationException refused = assertThrows(ValidationException.class,
                () -> service.divert(started.getVoyageId(), southWest.getPortId(), null));

        assertEquals("Aurora is already at South West.", refused.getMessage());
        assertEquals(east, stored(started.getVoyageId()).getDestination(), "nothing changed");
    }
}
