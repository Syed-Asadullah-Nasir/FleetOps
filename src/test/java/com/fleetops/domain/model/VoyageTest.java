package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class VoyageTest {

    private static Voyage voyage() {
        Vessel vessel = new Vessel("V-Aurora", "Aurora", "Container", 500, 300, 0.25, 14, new GeoPoint(25, 55));
        Port origin = new Port("P-Dubai", "Dubai", "UAE", new GeoPoint(25.27, 55.30));
        Port destination = new Port("P-Muscat", "Muscat", "Oman", new GeoPoint(23.61, 58.59));
        return new Voyage(vessel, origin, destination, null, LocalDateTime.of(2026, 11, 20, 8, 0));
    }

    private static List<Waypoint> route(int count) {
        List<Waypoint> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(new Waypoint(i, new GeoPoint(24 + i * 0.1, 56 + i * 0.1), false));
        }
        return list;
    }

    @Test
    void newVoyageIsPlannedWithoutARoute() {
        Voyage v = voyage();

        assertEquals(VoyageStatus.PLANNED, v.getStatus());
        assertEquals(RouteStatus.NO_ROUTE, v.getRouteStatus());
        assertTrue(v.getRoute().isEmpty());
        assertTrue(v.getHistory().isEmpty());
        assertNull(v.getDistanceNm());
        assertNull(v.getEstFuelT());
        assertNull(v.getFuelSufficient());
        assertNull(v.getFuelShortfallT());
        assertEquals("Dubai", v.getOrigin().getName());
        assertEquals("Muscat", v.getDestination().getName());
        assertNull(v.getRouteMessage());
    }

    @Test
    void theRouteMessageIsKeptButNotSerialized() throws Exception {
        Voyage v = voyage();
        v.setRouteMessage("No route available: blocked by a restricted area.");

        assertEquals("No route available: blocked by a restricted area.", v.getRouteMessage());
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.io.ObjectOutputStream out = new java.io.ObjectOutputStream(bytes)) {
            out.writeObject(v);
        }
        try (java.io.ObjectInputStream in = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            assertNull(((Voyage) in.readObject()).getRouteMessage(), "transient, like the database");
        }
    }

    @Test
    void holdSetsHeld() {
        Voyage v = voyage();

        v.hold();

        assertEquals(VoyageStatus.HELD, v.getStatus());
    }

    @Test
    void holdingAHeldVoyageStaysHeld() {
        Voyage v = voyage();
        v.hold();

        v.hold();

        assertEquals(VoyageStatus.HELD, v.getStatus());
    }

    @Test
    void divertReplacesTheRouteAndSetsDiverted() {
        Voyage v = voyage();
        v.getRoute().addAll(route(5));
        List<Waypoint> newRoute = route(2);

        v.divert(newRoute);

        assertEquals(VoyageStatus.DIVERTED, v.getStatus());
        assertEquals(RouteStatus.ROUTED, v.getRouteStatus());
        assertEquals(2, v.getRoute().size());
        assertSame(newRoute.get(0), v.getRoute().get(0));
    }

    @Test
    void divertWorksWhenTheNewRouteIsTheCurrentRouteList() {
        Voyage v = voyage();
        v.getRoute().addAll(route(3));

        v.divert(v.getRoute());

        assertEquals(3, v.getRoute().size());
    }

    @Test
    void divertNeedsAtLeastOneWaypoint() {
        Voyage v = voyage();

        assertThrows(IllegalArgumentException.class, () -> v.divert(List.of()));
        assertThrows(NullPointerException.class, () -> v.divert(null));
        assertEquals(VoyageStatus.PLANNED, v.getStatus());
    }

    @Test
    void overrideNeedsAWrittenReason() {
        Voyage v = voyage();

        assertThrows(IllegalArgumentException.class, () -> v.override(null));
        assertThrows(IllegalArgumentException.class, () -> v.override("   "));
        assertEquals(RouteStatus.NO_ROUTE, v.getRouteStatus());
        assertNull(v.getOverrideReason());
    }

    @Test
    void overrideRecordsTheReasonAndKeepsTheStatus() {
        Voyage v = voyage();

        v.override("  Urgent medical delivery  ");

        assertEquals(RouteStatus.OVERRIDDEN, v.getRouteStatus());
        assertEquals("Urgent medical delivery", v.getOverrideReason());
        assertEquals(VoyageStatus.PLANNED, v.getStatus());
    }

    @Test
    void completeSetsCompleted() {
        Voyage v = voyage();
        v.setStatus(VoyageStatus.IN_TRANSIT);

        v.complete();

        assertEquals(VoyageStatus.COMPLETED, v.getStatus());
    }

    @Test
    void finishedVoyagesRejectEveryChange() {
        for (VoyageStatus finished : new VoyageStatus[] {VoyageStatus.COMPLETED, VoyageStatus.CANCELLED}) {
            Voyage v = voyage();
            v.setStatus(finished);

            assertThrows(IllegalStateException.class, v::hold);
            assertThrows(IllegalStateException.class, () -> v.divert(route(1)));
            assertThrows(IllegalStateException.class, () -> v.override("reason"));
            assertThrows(IllegalStateException.class, v::complete);
            assertEquals(finished, v.getStatus());
        }
    }

    @Test
    void voyageEventKeepsItsDetailsAndTime() {
        Voyage v = voyage();

        VoyageEvent e = new VoyageEvent(v, null, VoyageEventType.HELD, "weather");

        assertSame(v, e.getVoyage());
        assertEquals(VoyageEventType.HELD, e.getEventType());
        assertEquals("weather", e.getNote());
        assertTrue(!e.getEventTime().isAfter(LocalDateTime.now()));
    }

    @Test
    void equalsUsesTheSavedId() {
        Voyage a = voyage();
        Voyage b = voyage();
        assertNotEquals(a, b);

        a.setVoyageId(11);
        b.setVoyageId(11);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }
}
