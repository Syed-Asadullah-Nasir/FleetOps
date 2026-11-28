package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AlertTest {

    private static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);
    private static final User OTHER = new User("omar", "h", "Omar", Role.DISPATCHER);

    private static Alert alert() {
        Vessel vessel = new Vessel("V-Aurora", "Aurora", "Container", 500, 300, 0.25, 14, new GeoPoint(25, 55));
        return new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Fuel is low", vessel);
    }

    @Test
    void newAlertIsOpenAndUnhandled() {
        Alert a = alert();

        assertEquals(AlertStatus.OPEN, a.getStatus());
        assertEquals(AlertType.LOW_FUEL, a.getType());
        assertEquals(AlertSeverity.WARNING, a.getSeverity());
        assertEquals("Fuel is low", a.getMessage());
        assertNotNull(a.getCreatedAt());
        assertNull(a.getHandledBy());
        assertNull(a.getHandledAt());
        assertNull(a.getResolutionNote());
    }

    @Test
    void acknowledgeRecordsWhoAndWhen() {
        Alert a = alert();

        a.acknowledge(DISPATCHER);

        assertEquals(AlertStatus.ACKNOWLEDGED, a.getStatus());
        assertSame(DISPATCHER, a.getHandledBy());
        assertNotNull(a.getHandledAt());
    }

    @Test
    void acknowledgeNeedsAnOpenAlertAndAUser() {
        Alert a = alert();
        assertThrows(NullPointerException.class, () -> a.acknowledge(null));

        a.acknowledge(DISPATCHER);
        assertThrows(IllegalStateException.class, () -> a.acknowledge(OTHER));
        assertSame(DISPATCHER, a.getHandledBy());

        a.resolve(DISPATCHER, null);
        assertThrows(IllegalStateException.class, () -> a.acknowledge(OTHER));
    }

    @Test
    void resolveAnAcknowledgedAlertRecordsNoteAndUser() {
        Alert a = alert();
        a.acknowledge(DISPATCHER);

        a.resolve(OTHER, "Refuelled");

        assertEquals(AlertStatus.RESOLVED, a.getStatus());
        assertEquals("Refuelled", a.getResolutionNote());
        assertSame(OTHER, a.getHandledBy());
    }

    @Test
    void anOpenAlertCanBeResolvedDirectlyWithoutAComment() {
        Alert a = alert();

        a.resolve(DISPATCHER, null);

        assertEquals(AlertStatus.RESOLVED, a.getStatus());
        assertNull(a.getResolutionNote());
        assertSame(DISPATCHER, a.getHandledBy());
        assertNotNull(a.getHandledAt());
    }

    @Test
    void automaticResolutionKeepsAnEarlierHandler() {
        Alert a = alert();
        a.acknowledge(DISPATCHER);

        a.resolve(null, "auto-resolved");

        assertEquals(AlertStatus.RESOLVED, a.getStatus());
        assertEquals("auto-resolved", a.getResolutionNote());
        assertSame(DISPATCHER, a.getHandledBy());
    }

    @Test
    void automaticResolutionOfAnUntouchedAlertHasNoHandler() {
        Alert a = alert();

        a.resolve(null, "auto-resolved");

        assertEquals(AlertStatus.RESOLVED, a.getStatus());
        assertNull(a.getHandledBy());
        assertNotNull(a.getHandledAt());
    }

    @Test
    void aResolvedAlertCannotBeResolvedAgain() {
        Alert a = alert();
        a.resolve(DISPATCHER, "done");

        assertThrows(IllegalStateException.class, () -> a.resolve(OTHER, "again"));
        assertEquals("done", a.getResolutionNote());
        assertSame(DISPATCHER, a.getHandledBy());
    }

    @Test
    void equalsUsesTheSavedId() {
        Alert a = alert();
        Alert b = alert();
        assertNotEquals(a, b);

        a.setAlertId(5);
        b.setAlertId(5);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }
}
