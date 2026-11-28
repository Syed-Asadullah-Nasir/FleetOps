package com.fleetops.observer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Vessel;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FleetEventTest {

    private static Alert alert() {
        Vessel vessel = new Vessel("V-Aurora", "Aurora", "Oil", 100, 50, 0.1, 10, new GeoPoint(25, 55));
        return new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Fuel is low, secret detail 42", vessel);
    }

    @Test
    void theEventTypesAreTheSixFromTheClassCatalogAndPortChanged() {
        assertEquals(List.of("ALERT_RAISED", "VESSEL_MOVED", "VOYAGE_CHANGED", "INCIDENT_REPORTED", "CHAT_MESSAGE",
                "ZONE_CHANGED", "PORT_CHANGED"), Arrays.stream(FleetEventType.values()).map(Enum::name).toList());
    }

    @Test
    void anEventKeepsItsTypeAndPayload() {
        Alert payload = alert();

        FleetEvent event = new FleetEvent(FleetEventType.ALERT_RAISED, payload);

        assertEquals(FleetEventType.ALERT_RAISED, event.getType());
        assertSame(payload, event.getPayload());
    }

    @Test
    void theTimestampIsTheTimeOfCreation() {
        LocalDateTime before = LocalDateTime.now();

        FleetEvent event = new FleetEvent(FleetEventType.CHAT_MESSAGE, "hello");

        LocalDateTime after = LocalDateTime.now();
        assertFalse(event.getTimestamp().isBefore(before));
        assertFalse(event.getTimestamp().isAfter(after));
    }

    @Test
    void typeAndPayloadAreRequired() {
        assertThrows(NullPointerException.class, () -> new FleetEvent(null, "payload"));
        assertThrows(NullPointerException.class, () -> new FleetEvent(FleetEventType.ZONE_CHANGED, null));
    }

    @Test
    void anEventIsInternalUnlessThePollerCreatedIt() {
        FleetEvent internal = new FleetEvent(FleetEventType.ALERT_RAISED, alert());
        FleetEvent polled = FleetEvent.external(FleetEventType.ALERT_RAISED,
                new ChangeNotice(com.fleetops.domain.enums.ChangeSource.ALERTS));

        assertFalse(internal.isExternal());
        assertTrue(polled.isExternal());
        assertEquals(FleetEventType.ALERT_RAISED, polled.getType());
        assertTrue(polled.toString().contains("external"), polled.toString());
    }

    @Test
    void anExternalEventNeedsATypeAndAPayloadToo() {
        assertThrows(NullPointerException.class, () -> FleetEvent.external(null, "payload"));
        assertThrows(NullPointerException.class, () -> FleetEvent.external(FleetEventType.ZONE_CHANGED, null));
        assertThrows(NullPointerException.class, () -> new ChangeNotice(null));
    }

    @Test
    void toStringNamesTheTypeAndPayloadClassButNotThePayloadContent() {
        FleetEvent event = new FleetEvent(FleetEventType.ALERT_RAISED, alert());

        String text = event.toString();

        assertTrue(text.contains("ALERT_RAISED"), text);
        assertTrue(text.contains("Alert"), text);
        assertFalse(text.contains("secret detail 42"), text);
    }
}
