package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Planning, editing, starting and cancelling voyages (FR-23 to FR-26, FR-31, FR-32, FR-74, FR-76, FR-77). */
@Tag("unit")
class VoyageServicePlanTest extends VoyageServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    // --- plan (FR-23 to FR-26) -----------------------------------------------------------------------

    @Test
    void aVoyageBetweenTwoPortsGetsItsRouteDistanceArrivalAndFuelCheck() {
        Voyage voyage = planWestToEast();

        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
        assertSame(west, voyage.getOrigin());
        assertNull(voyage.getOriginPoint());
        assertEquals(List.of(west.getLocation(), east.getLocation()),
                voyage.getRoute().stream().map(w -> w.getPoint()).toList());
        double distance = west.getLocation().distanceNmTo(east.getLocation());
        assertEquals(distance, voyage.getDistanceNm(), 1e-6);
        assertEquals(DEPARTURE.plusSeconds(Math.round(distance / 14 * 3600)), voyage.getEta());
        assertEquals(distance, voyage.getEstFuelT(), 1e-6, "default burn rate 1 t/NM");
        assertTrue(voyage.getFuelSufficient());
        assertEquals(0.0, voyage.getFuelShortfallT());
        assertSame(DISPATCHER, voyage.getPlannedBy());
        assertEquals(DEPARTURE, voyage.getDepartureTime());
    }

    @Test
    void planningRecordsACreatedEventAndAnnouncesTheVoyage() {
        Voyage voyage = planWestToEast();

        VoyageEvent created = lastEvent(voyage);
        assertEquals(VoyageEventType.CREATED, created.getEventType());
        assertSame(DISPATCHER, created.getPerformedBy());
        assertEquals(1, published.size());
        assertEquals(FleetEventType.VOYAGE_CHANGED, published.get(0).getType());
        assertSame(voyage, published.get(0).getPayload());
        assertSame(voyage, stored(voyage.getVoyageId()));
    }

    @Test
    void theOriginCanBeTheVesselsCurrentPosition() {
        Voyage voyage = service.planVoyage(vessel.getVesselId(), 0, east.getPortId(), DEPARTURE);

        assertNull(voyage.getOrigin());
        assertEquals(vessel.getPosition(), voyage.getOriginPoint());
        assertEquals(vessel.getPosition(), voyage.getRoute().get(0).getPoint());
    }

    @Test
    void theVesselStaysIdleUntilTheVoyageStarts() {
        planWestToEast();

        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void withoutARouteTheVoyageIsSavedAsNoRouteWithTheCause() {
        blockStrait();

        Voyage voyage = planWestToEast();

        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertTrue(voyage.getRoute().isEmpty(), "no route through the restricted area is kept (FR-26)");
        assertNull(voyage.getDistanceNm());
        assertNull(voyage.getEta());
        assertNull(voyage.getFuelSufficient());
        assertTrue(voyage.getRouteMessage().startsWith("No route available"), voyage.getRouteMessage());
        assertTrue(voyage.getRouteMessage().contains(RoutingService.CAUSE_BLOCKED), voyage.getRouteMessage());
        assertEquals(voyage.getRouteMessage(), lastEvent(voyage).getNote());
        assertSame(voyage, stored(voyage.getVoyageId()), "saved so that hold, divert or override can follow");
        assertEquals(1, published.size(), "announced, so an alert can be raised (FR-26)");
    }

    @Test
    void notEnoughFuelIsFlaggedWithTheShortfall() {
        vessel.setFuelCurrentT(300);

        Voyage voyage = planWestToEast();

        assertFalse(voyage.getFuelSufficient());
        double expected = voyage.getEstFuelT() + 100 - 300;
        assertEquals(expected, voyage.getFuelShortfallT(), 1e-6);
        assertTrue(voyage.getRouteMessage().contains("Not enough fuel"), voyage.getRouteMessage());
    }

    // --- rules for a new voyage (FR-24, FR-71, FR-74, FR-77) -----------------------------------------

    @Test
    void originAndDestinationMustNotBeTheSamePort() {
        vessel.setPosition(west.getLocation());
        assertField("destinationId", () -> service.planVoyage(1, west.getPortId(), west.getPortId(), DEPARTURE));
    }

    @Test
    void aVesselAlreadyAtTheDestinationCannotSailThere() {
        vessel.setPosition(east.getLocation());

        assertField("destinationId", () -> service.planVoyage(1, 0, east.getPortId(), DEPARTURE));
    }

    @Test
    void aVesselCanHaveOnlyOneActiveVoyage() {
        planWestToEast();

        assertField("vesselId", () -> planWestToEast());
    }

    @Test
    void afterCancellingTheVesselCanBePlannedAgain() {
        service.cancel(planWestToEast().getVoyageId());

        assertEquals(2, planWestToEast().getVoyageId());
    }

    @Test
    void retiredVesselsAndInvalidPositionsCannotBeAssigned() {
        vessel.setStatus(VesselStatus.RETIRED);
        assertField("vesselId", () -> planWestToEast());

        vessel.setStatus(VesselStatus.POSITION_INVALID);
        assertField("vesselId", () -> planWestToEast());
    }

    @Test
    void aVesselWithoutFuelCannotBeAssigned() {
        vessel.setFuelCurrentT(0);

        assertField("fuelCurrentT", () -> planWestToEast());
    }

    @Test
    void missingOrUnusableInputIsRejected() {
        vessel.setPosition(west.getLocation());
        assertField("departureTime", () -> service.planVoyage(1, west.getPortId(), east.getPortId(), null));
        assertField("vesselId", () -> service.planVoyage(99, west.getPortId(), east.getPortId(), DEPARTURE));
        assertField("originPortId", () -> service.planVoyage(1, 99, east.getPortId(), DEPARTURE));
        assertField("destinationId", () -> service.planVoyage(1, west.getPortId(), 99, DEPARTURE));
        east.setActive(false);
        assertField("destinationId", () -> planWestToEast());
        verify(voyages, never()).save(any());
        assertTrue(published.isEmpty());
    }

    @Test
    void onlyDispatchersPlanVoyages() {
        for (User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> planWestToEast());
        }
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> planWestToEast());
        verify(voyages, never()).save(any());
    }

    @Test
    void aFailedSaveAnnouncesNothing() {
        when(voyages.save(any(Voyage.class))).thenThrow(new ConcurrentUpdateException("Voyage"));

        assertThrows(ConcurrentUpdateException.class, () -> planWestToEast());
        assertTrue(published.isEmpty());
    }

    // --- edit (FR-32) --------------------------------------------------------------------------------

    @Test
    void aPlannedVoyageCanBeEdited() {
        Voyage voyage = planWestToEast();
        vessel.setPosition(southWest.getLocation());

        Voyage edited = service.editVoyage(voyage.getVoyageId(), southWest.getPortId(), northEast.getPortId(), DEPARTURE.plusDays(1));

        assertSame(southWest, edited.getOrigin());
        assertSame(northEast, edited.getDestination());
        assertEquals(DEPARTURE.plusDays(1), edited.getDepartureTime());
        assertEquals(northEast.getLocation(), edited.getRoute().get(edited.getRoute().size() - 1).getPoint());
        assertEquals(VoyageEventType.RECALCULATED, lastEvent(edited).getEventType());
        assertTrue(lastEvent(edited).getNote().startsWith("Voyage edited."));
        assertEquals(2, published.size());
    }

    @Test
    void editingToTheVesselsPositionAsOriginWorksToo() {
        Voyage voyage = planWestToEast();

        Voyage edited = service.editVoyage(voyage.getVoyageId(), 0, east.getPortId(), DEPARTURE);

        assertNull(edited.getOrigin());
        assertEquals(vessel.getPosition(), edited.getOriginPoint());
    }

    @Test
    void anEditCanLeadToNoRoute() {
        Voyage voyage = planWestToEast();
        blockStrait();
        vessel.setPosition(west.getLocation());

        Voyage edited = service.editVoyage(voyage.getVoyageId(), west.getPortId(), east.getPortId(), DEPARTURE);

        assertEquals(RouteStatus.NO_ROUTE, edited.getRouteStatus());
        assertTrue(edited.getRoute().isEmpty());
    }

    @Test
    void onlyPlannedVoyagesThatHaveNotStartedCanBeEdited() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());

        assertField("status", () -> service.editVoyage(voyage.getVoyageId(), west.getPortId(), northEast.getPortId(), DEPARTURE));
    }

    @Test
    void editingKeepsTheOtherRules() {
        Voyage voyage = planWestToEast();
        vessel.setPosition(east.getLocation());

        assertField("destinationId", () -> service.editVoyage(voyage.getVoyageId(), east.getPortId(), east.getPortId(), DEPARTURE));
        vessel.setPosition(west.getLocation());
        assertField("departureTime", () -> service.editVoyage(voyage.getVoyageId(), west.getPortId(), east.getPortId(), null));
        assertField("voyageId", () -> service.editVoyage(99, west.getPortId(), east.getPortId(), DEPARTURE));
    }

    // --- origin rule (approved extension, narrows FR-23) --------------------------------------------------

    @Test
    void aVesselAtSeaCannotStartFromAPort() {
        vessel.setPosition(RoutingServiceTest.p(2, 2));

        ValidationException e = assertThrows(ValidationException.class,
                () -> service.planVoyage(1, west.getPortId(), east.getPortId(), DEPARTURE));

        assertEquals("originPortId", e.getField());
        assertEquals("V-1 Aurora is at sea; a voyage can only start from its current position.", e.getMessage());
        verify(voyages, never()).save(any());
    }

    @Test
    void aVesselAtAPortCanStartFromThatPortLikeFromItsCurrentPosition() {
        vessel.setPosition(west.getLocation());

        Voyage fromPort = service.planVoyage(1, west.getPortId(), east.getPortId(), DEPARTURE);

        assertSame(west, fromPort.getOrigin());
        assertEquals(vessel.getPosition(), fromPort.getRoute().get(0).getPoint(), "the route starts where the vessel is");
        assertEquals(java.util.Optional.of(west), service.originPortOf(1));
        service.cancel(fromPort.getVoyageId());
        Voyage fromPosition = service.planVoyage(1, 0, east.getPortId(), DEPARTURE);
        assertEquals(fromPosition.getDistanceNm(), fromPort.getDistanceNm(), 1e-6, "the same route as from the current position");
    }

    @Test
    void aVesselAtAPortCannotStartFromAnotherPort() {
        vessel.setPosition(west.getLocation());

        ValidationException e = assertThrows(ValidationException.class,
                () -> service.planVoyage(1, southWest.getPortId(), east.getPortId(), DEPARTURE));

        assertEquals("originPortId", e.getField());
        assertEquals("V-1 Aurora is at West Harbour; a voyage can only start from its current position or from West Harbour.",
                e.getMessage());
    }

    @Test
    void anEditIsCheckedByTheOriginRuleToo() {
        Voyage voyage = planWestToEast();
        vessel.setPosition(RoutingServiceTest.p(2, 2));

        assertField("originPortId", () -> service.editVoyage(voyage.getVoyageId(), west.getPortId(), east.getPortId(), DEPARTURE));
        Voyage edited = service.editVoyage(voyage.getVoyageId(), 0, east.getPortId(), DEPARTURE);
        assertNull(edited.getOrigin());
    }

    @Test
    void theOriginPortOfAVesselAtSeaIsEmptyAndOnlyDispatchersAsk() {
        vessel.setPosition(RoutingServiceTest.p(2, 2));
        assertTrue(service.originPortOf(1).isEmpty());

        org.mockito.Mockito.when(auth.currentUser()).thenReturn(OPERATOR);
        assertThrows(com.fleetops.exception.AccessDeniedException.class, () -> service.originPortOf(1));
    }

    @Test
    void anExistingVoyageWhoseOriginIsNoLongerWhereTheVesselIsIsStillRecalculated() {
        // Planned from West Harbour; the vessel is back at sea (fixture position), the voyage keeps its origin.
        Voyage voyage = planWestToEast();
        assertTrue(vessel.getPosition().distanceNmTo(west.getLocation()) > 10);
        blockStrait();
        service.onEvent(new com.fleetops.observer.FleetEvent(com.fleetops.observer.FleetEventType.ZONE_CHANGED,
                RoutingServiceTest.strait()));
        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());

        activeZones.clear();
        service.recalculate(voyage.getVoyageId());

        assertSame(west, voyage.getOrigin(), "the old origin is kept");
        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
    }

    // --- start (FR-31) -------------------------------------------------------------------------------

    @Test
    void startingPutsTheVoyageInTransitAndTheVesselOnVoyage() {
        Voyage voyage = planWestToEast();

        service.start(voyage.getVoyageId());

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
        assertEquals(VoyageEventType.STARTED, lastEvent(voyage).getEventType());
        assertEquals(2, published.size());
    }

    @Test
    void aVoyageWithoutARouteCannotStart() {
        blockStrait();
        Voyage voyage = planWestToEast();

        assertField("routeStatus", () -> service.start(voyage.getVoyageId()));
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void aVoyageCannotStartTwice() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());

        assertField("status", () -> service.start(voyage.getVoyageId()));
    }

    // --- cancel (FR-32, FR-76) -----------------------------------------------------------------------

    @Test
    void aPlannedVoyageCanBeCancelled() {
        Voyage voyage = planWestToEast();

        service.cancel(voyage.getVoyageId());

        assertEquals(VoyageStatus.CANCELLED, voyage.getStatus());
        assertEquals(VoyageEventType.CANCELLED, lastEvent(voyage).getEventType());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void aVoyageInTransitCanBeCancelledSoTheVesselCanLaterBeRetired() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());

        service.cancel(voyage.getVoyageId());

        assertEquals(VoyageStatus.CANCELLED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void aVesselUnderAssistanceKeepsItsStatusWhenTheVoyageIsCancelled() {
        Voyage voyage = planWestToEast();
        vessel.setStatus(VesselStatus.UNDER_ASSISTANCE);

        service.cancel(voyage.getVoyageId());

        assertEquals(VesselStatus.UNDER_ASSISTANCE, vessel.getStatus());
    }

    @Test
    void aFinishedVoyageCannotBeCancelledAgain() {
        Voyage voyage = planWestToEast();
        service.cancel(voyage.getVoyageId());

        assertField("status", () -> service.cancel(voyage.getVoyageId()));
    }

    @Test
    void onlyDispatchersChangeVoyages() {
        Voyage voyage = planWestToEast();
        when(auth.currentUser()).thenReturn(ADMIN);

        assertThrows(AccessDeniedException.class, () -> service.start(voyage.getVoyageId()));
        assertThrows(AccessDeniedException.class, () -> service.cancel(voyage.getVoyageId()));
        assertThrows(AccessDeniedException.class,
                () -> service.editVoyage(voyage.getVoyageId(), west.getPortId(), east.getPortId(), DEPARTURE));
    }

    @Test
    void theEtaUsesTheVesselSpeed() {
        vessel.setSpeedKnots(7);

        Voyage voyage = planWestToEast();

        Duration sailing = Duration.between(DEPARTURE, voyage.getEta());
        assertEquals(voyage.getDistanceNm() / 7, sailing.getSeconds() / 3600.0, 1e-3);
    }
}
