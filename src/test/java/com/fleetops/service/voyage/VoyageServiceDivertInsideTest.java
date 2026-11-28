package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Confirming a diversion option for a vessel inside an active restricted area (FR-27, FR-29, FR-68, FR-69). */
@Tag("unit")
class VoyageServiceDivertInsideTest extends VoyageServiceFixture {

    private Voyage voyage;

    /** West Harbour to East Harbour under way; then the strait is blocked with the vessel inside it. */
    @BeforeEach
    void vesselInsideTheBlockedStrait() {
        voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(2, 5.3));
        blockStrait();
    }

    private static boolean hasEvent(Voyage voyage, VoyageEventType type) {
        return voyage.getHistory().stream().map(VoyageEvent::getEventType).anyMatch(type::equals);
    }

    @Test
    void aPortOutsideEveryZoneIsReachedWithTheExitLegAndNoOverride() {
        service.divert(voyage.getVoyageId(), southWest.getPortId(), null);

        assertEquals(VoyageStatus.DIVERTED, voyage.getStatus());
        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
        assertEquals(southWest, voyage.getDestination());
        assertEquals(RoutingServiceTest.p(2, 5.3), voyage.getRoute().get(0).getPoint());
        assertTrue(voyage.getRoute().get(0).isExitLeg(), "the route starts with the exit leg");
        verify(audit, never()).record(any(), any(), anyInt(), eq("OVERRIDE"), anyString(), anyString());
    }

    @Test
    void aPortInsideAZoneNeedsAWrittenReason() {
        activeZones.add(RoutingServiceTest.zone("South West zone", 0, 0, 1, 1));

        ValidationException e = assertThrows(ValidationException.class,
                () -> service.divert(voyage.getVoyageId(), southWest.getPortId(), null));

        assertEquals("portId", e.getField());
        assertTrue(e.getMessage().contains("inside active restricted areas"), e.getMessage());
        assertEquals(east, voyage.getDestination(), "nothing changed");
    }

    @Test
    void withAReasonAPortInsideAZoneIsDivertedToAndTheOverrideIsAudited() {
        activeZones.add(RoutingServiceTest.zone("South West zone", 0, 0, 1, 1));

        service.divert(voyage.getVoyageId(), southWest.getPortId(), "Shelter in the harbour, cleared by the port");

        assertEquals(southWest, voyage.getDestination());
        assertEquals(VoyageStatus.DIVERTED, voyage.getStatus());
        assertEquals(RouteStatus.OVERRIDDEN, voyage.getRouteStatus());
        assertTrue(hasEvent(voyage, VoyageEventType.DIVERTED));
        assertTrue(hasEvent(voyage, VoyageEventType.OVERRIDDEN));
        verify(audit).record(eq(DISPATCHER), eq(AuditEntityType.VOYAGE), eq(voyage.getVoyageId()), eq("OVERRIDE"), anyString(),
                eq(RouteStatus.OVERRIDDEN.name()));
    }

    @Test
    void fromInsideAZoneTheCurrentDestinationCanBeChosenWithAnOverride() {
        activeZones.add(RoutingServiceTest.zone("East zone", 1, 8, 3, 10));

        assertThrows(ValidationException.class, () -> service.divert(voyage.getVoyageId(), east.getPortId(), null));
        service.divert(voyage.getVoyageId(), east.getPortId(), "Cargo must reach East Harbour, escort arranged");

        assertEquals(east, voyage.getDestination());
        assertEquals(RouteStatus.OVERRIDDEN, voyage.getRouteStatus());
        assertEquals(east.getLocation(), voyage.getRoute().get(voyage.getRoute().size() - 1).getPoint());
    }
}
