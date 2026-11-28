package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Recalculation on demand and after a restricted area changes, and exit routes (FR-30, FR-36, FR-68). */
@Tag("unit")
class VoyageServiceRecalculateTest extends VoyageServiceFixture {

    /** A zone in the west basin around the vessel's default position (2, 2). */
    private static RestrictedArea reef() {
        return RoutingServiceTest.zone("Reef", 1, 1.5, 3, 2.5);
    }

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private static VoyageEvent lastEvent(Voyage voyage) {
        return voyage.getHistory().get(voyage.getHistory().size() - 1);
    }

    private void zoneChanged() {
        service.onEvent(new FleetEvent(FleetEventType.ZONE_CHANGED, RoutingServiceTest.strait()));
    }

    // --- recalculate on demand (FR-30, FR-36) --------------------------------------------------------

    @Test
    void aBlockedVoyageGetsARouteOnceTheZoneIsGone() {
        blockStrait();
        Voyage voyage = planWestToEast();
        activeZones.clear();

        Voyage recalculated = service.recalculate(voyage.getVoyageId());

        assertEquals(RouteStatus.ROUTED, recalculated.getRouteStatus());
        assertFalse(recalculated.getRoute().isEmpty());
        assertEquals(VoyageEventType.RECALCULATED, lastEvent(recalculated).getEventType());
        assertTrue(lastEvent(recalculated).getNote().startsWith("Recalculated on request."));
        assertEquals(2, published.size());
    }

    @Test
    void aRecalculationCanFindThatTheWayIsNowBlocked() {
        Voyage voyage = planWestToEast();
        blockStrait();

        Voyage recalculated = service.recalculate(voyage.getVoyageId());

        assertEquals(RouteStatus.NO_ROUTE, recalculated.getRouteStatus());
        assertTrue(recalculated.getRoute().isEmpty());
        assertEquals(VoyageStatus.PLANNED, recalculated.getStatus());
        assertTrue(recalculated.getRouteMessage().contains(RoutingService.CAUSE_BLOCKED));
    }

    @Test
    void aHeldVoyageContinuesWhenARouteIsFoundAgain() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());
        activeZones.clear();

        service.recalculate(voyage.getVoyageId());

        assertEquals(VoyageStatus.PLANNED, voyage.getStatus());
        assertEquals(VesselStatus.IDLE, vessel.getStatus());
    }

    @Test
    void aHeldVoyageStaysHeldWhileThereIsStillNoRoute() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.hold(voyage.getVoyageId());

        service.recalculate(voyage.getVoyageId());

        assertEquals(VoyageStatus.HELD, voyage.getStatus());
        assertEquals(VesselStatus.HELD, vessel.getStatus());
    }

    @Test
    void aRealRouteReplacesAnOverride() {
        blockStrait();
        Voyage voyage = planWestToEast();
        service.overrideRoute(voyage.getVoyageId(), "Escort");
        activeZones.clear();

        service.recalculate(voyage.getVoyageId());

        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
        assertNull(voyage.getOverrideReason());
    }

    @Test
    void underwayTheRouteStartsAtTheVesselAndTheArrivalIsCountedFromNow() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        vessel.setPosition(RoutingServiceTest.p(2, 3));
        LocalDateTime before = LocalDateTime.now();

        service.recalculate(voyage.getVoyageId());

        assertEquals(RoutingServiceTest.p(2, 3), voyage.getRoute().get(0).getPoint());
        long seconds = Math.round(voyage.getDistanceNm() / 14 * 3600);
        assertFalse(voyage.getEta().isBefore(before.plusSeconds(seconds)));
        assertFalse(voyage.getEta().isAfter(LocalDateTime.now().plusSeconds(seconds)));
    }

    @Test
    void theFuelCheckIsRepeated() {
        Voyage voyage = planWestToEast();
        assertTrue(voyage.getFuelSufficient());
        vessel.setFuelCurrentT(200);

        service.recalculate(voyage.getVoyageId());

        assertFalse(voyage.getFuelSufficient());
        assertTrue(voyage.getFuelShortfallT() > 0);
    }

    // --- exit route (FR-68) --------------------------------------------------------------------------

    @Test
    void aVesselInsideAZoneGetsAnExitRoute() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        activeZones.add(reef());

        Voyage exit = service.requestExitRoute(voyage.getVoyageId());

        assertEquals(vessel.getPosition(), exit.getRoute().get(0).getPoint());
        assertTrue(exit.getRoute().get(0).isExitLeg());
        assertTrue(exit.getRoute().get(1).isExitLeg());
        assertFalse(exit.getRoute().get(exit.getRoute().size() - 1).isExitLeg());
        assertEquals(east.getLocation(), exit.getRoute().get(exit.getRoute().size() - 1).getPoint());
        assertEquals(RouteStatus.ROUTED, exit.getRouteStatus());
        assertEquals(VoyageEventType.EXIT_ROUTE, lastEvent(exit).getEventType());
    }

    @Test
    void anExitRouteLetsAHeldVoyageContinue() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        activeZones.add(reef());
        service.recalculate(voyage.getVoyageId());
        service.hold(voyage.getVoyageId());

        service.requestExitRoute(voyage.getVoyageId());

        assertEquals(VoyageStatus.IN_TRANSIT, voyage.getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessel.getStatus());
    }

    @Test
    void aVesselOutsideEveryZoneIsToldToRecalculate() {
        Voyage voyage = planWestToEast();

        assertField("vesselId", () -> service.requestExitRoute(voyage.getVoyageId()));
        assertTrue(voyage.getRoute().stream().noneMatch(Waypoint::isExitLeg));
    }

    @Test
    void withoutAnExitPathTheVoyageHasNoRoute() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        activeZones.add(RoutingServiceTest.zone("Everything", -1, -1, 5, 11));

        Voyage exit = service.requestExitRoute(voyage.getVoyageId());

        assertEquals(RouteStatus.NO_ROUTE, exit.getRouteStatus());
        assertTrue(exit.getRoute().isEmpty());
        assertTrue(exit.getRouteMessage().startsWith("No route available"), exit.getRouteMessage());
        assertEquals(VoyageEventType.EXIT_ROUTE, lastEvent(exit).getEventType());
    }

    // --- automatic recalculation after a zone change (FR-30) -----------------------------------------

    @Test
    void aZoneChangeRecalculatesPlannedAndInTransitVoyages() {
        Voyage voyage = planWestToEast();
        service.start(voyage.getVoyageId());
        published.clear();
        blockStrait();

        zoneChanged();

        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        assertTrue(lastEvent(voyage).getNote().startsWith("Recalculated after a restricted area changed."));
        assertEquals(DISPATCHER, lastEvent(voyage).getPerformedBy());
        assertEquals(1, published.size());
    }

    @Test
    void heldOverriddenAndFinishedVoyagesAreLeftAlone() {
        blockStrait();
        Voyage held = planWestToEast();
        service.hold(held.getVoyageId());
        int heldEvents = held.getHistory().size();

        zoneChanged();

        assertEquals(heldEvents, held.getHistory().size(), "held: the Dispatcher decides (FR-73)");
        service.cancel(held.getVoyageId());

        Voyage overridden = planWestToEast();
        service.overrideRoute(overridden.getVoyageId(), "Escort");
        int overriddenEvents = overridden.getHistory().size();
        zoneChanged();
        assertEquals(overriddenEvents, overridden.getHistory().size());
        assertEquals(RouteStatus.OVERRIDDEN, overridden.getRouteStatus());
    }

    @Test
    void otherEventsAndAMissingUserAreIgnored() {
        Voyage voyage = planWestToEast();
        blockStrait();
        int events = voyage.getHistory().size();

        service.onEvent(new FleetEvent(FleetEventType.VOYAGE_CHANGED, voyage));
        when(auth.currentUser()).thenReturn(null);
        zoneChanged();

        assertEquals(events, voyage.getHistory().size());
        assertEquals(RouteStatus.ROUTED, voyage.getRouteStatus());
    }

    @Test
    void aVoyageThatCannotBeSavedDoesNotBreakTheListener() {
        planWestToEast();
        blockStrait();
        when(voyages.save(any(Voyage.class))).thenThrow(new ConcurrentUpdateException("Voyage"));

        assertDoesNotThrow(this::zoneChanged);
    }

    @Test
    void onlyDispatchersRecalculateOrRequestExitRoutes() {
        Voyage voyage = planWestToEast();
        when(auth.currentUser()).thenReturn(ADMIN);

        assertThrows(AccessDeniedException.class, () -> service.recalculate(voyage.getVoyageId()));
        assertThrows(AccessDeniedException.class, () -> service.requestExitRoute(voyage.getVoyageId()));
    }

    @Test
    void finishedVoyagesCannotBeRecalculated() {
        Voyage voyage = planWestToEast();
        service.cancel(voyage.getVoyageId());

        assertField("status", () -> service.recalculate(voyage.getVoyageId()));
        assertField("status", () -> service.requestExitRoute(voyage.getVoyageId()));
    }
}
