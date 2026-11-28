package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the defaults that the convenience constructors give new objects. */
@Tag("unit")
class ModelConstructorsTest {

    private static final User USER = new User("u", "h", "User", Role.DISPATCHER);
    private static final GeoPoint POINT = new GeoPoint(25, 55);
    private static final Vessel VESSEL = new Vessel("V-V", "V", "Oil", 100, 50, 0.1, 10, POINT);

    private static void assertJustNow(LocalDateTime time) {
        assertNotNull(time);
        assertFalse(time.isAfter(LocalDateTime.now().plusSeconds(1)));
        assertTrue(time.isAfter(LocalDateTime.now().minusMinutes(1)));
    }

    @Test
    void portIsActive() {
        Port port = new Port("P-Dubai", "Dubai", "UAE", POINT);

        assertTrue(port.isActive());
        assertEquals("Dubai", port.getName());
        assertEquals("UAE", port.getCountry());
        assertSame(POINT, port.getLocation());
    }

    @Test
    void waypointKeepsSequenceAndExitFlag() {
        Waypoint w = new Waypoint(3, POINT, true);

        assertEquals(3, w.getSeq());
        assertTrue(w.isExitLeg());
        assertSame(POINT, w.getPoint());
    }

    @Test
    void alertRuleKeepsOptionalThreshold() {
        AlertRule withThreshold = new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 5.0, true,
                AlertSeverity.WARNING, USER);
        AlertRule without = new AlertRule(AlertType.NO_ROUTE, null, false, AlertSeverity.CRITICAL, USER);

        assertEquals(5.0, withThreshold.getThreshold());
        assertTrue(withThreshold.isEnabled());
        assertNull(without.getThreshold());
        assertFalse(without.isEnabled());
        assertSame(USER, without.getUpdatedBy());
    }

    @Test
    void incidentStartsOpenAndReportedNow() {
        Incident incident = new Incident(VESSEL, null, USER, IncidentType.MECHANICAL, "Engine failure", POINT,
                IncidentSeverity.HIGH);

        assertEquals(IncidentStatus.OPEN, incident.getStatus());
        assertJustNow(incident.getReportedAt());
        assertNull(incident.getResolvedAt());
        assertNull(incident.getVoyage());
        assertSame(VESSEL, incident.getVessel());
        assertSame(POINT, incident.getLocation());
        assertEquals("Engine failure", incident.getDescription());
    }

    @Test
    void assistanceRequestStartsOpenAndCreatedNow() {
        AssistanceRequest request = new AssistanceRequest(VESSEL, null, USER, AssistanceType.TOWING);

        assertEquals(IncidentStatus.OPEN, request.getStatus());
        assertJustNow(request.getCreatedAt());
        assertNull(request.getClosedAt());
        assertNull(request.getAssignedTo());
        assertNull(request.getIncident());
        assertEquals(AssistanceType.TOWING, request.getAssistanceType());
    }

    @Test
    void chatMessageIsSentNow() {
        ChatMessage message = new ChatMessage(VESSEL, USER, "Need help");

        assertJustNow(message.getSentAt());
        assertEquals("Need help", message.getBody());
        assertSame(USER, message.getSender());
        assertNull(message.getIncident());
        assertNull(message.getAssistanceRequest());
    }

    @Test
    void systemSettingIsUpdatedNow() {
        SystemSetting setting = new SystemSetting("fuel.reserve.t", "20", USER);

        assertJustNow(setting.getUpdatedAt());
        assertEquals("fuel.reserve.t", setting.getKey());
        assertEquals("20", setting.getValue());
    }

    @Test
    void auditLogIsLoggedNow() {
        AuditLog log = new AuditLog(USER, AuditEntityType.VOYAGE, 12, "OVERRIDE", null, "OVERRIDDEN");

        assertJustNow(log.getLoggedAt());
        assertEquals(12, log.getEntityId());
        assertEquals("OVERRIDE", log.getAction());
        assertNull(log.getOldValue());
        assertEquals("OVERRIDDEN", log.getNewValue());
    }

    @Test
    void reportAndSnapshotAreCreatedNowAndCopyTheirPayload() {
        byte[] data = {1, 2, 3};

        Report report = new Report("FLEET_STATUS", USER, "from=2026-11-01", data);
        SettingsSnapshot snapshot = new SettingsSnapshot("before-change", USER, data);
        data[0] = 99;

        assertJustNow(report.getGeneratedAt());
        assertJustNow(snapshot.getCreatedAt());
        assertArrayEquals(new byte[] {1, 2, 3}, report.getPayload());
        assertArrayEquals(new byte[] {1, 2, 3}, snapshot.getPayload());
        assertEquals("FLEET_STATUS", report.getReportType());
        assertEquals("from=2026-11-01", report.getParameters());
        assertEquals("before-change", snapshot.getName());
    }

    @Test
    void reportAndSnapshotAcceptANullPayload() {
        assertNull(new Report("T", USER, null, null).getPayload());
        assertNull(new SettingsSnapshot("S", USER, null).getPayload());
    }

    @Test
    void getPayloadReturnsACopy() {
        Report report = new Report("T", USER, null, new byte[] {1, 2});

        report.getPayload()[0] = 50;

        assertArrayEquals(new byte[] {1, 2}, report.getPayload());
    }
}
