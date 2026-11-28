package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Serialization checks for NFR-24: fixed serialVersionUID so that incompatible files are detected. */
@Tag("unit")
class ModelSerializationTest {

    static Stream<Class<?>> serializableClasses() {
        return Stream.of(GeoPoint.class, User.class, Vessel.class, Port.class, Waypoint.class, RestrictedArea.class,
                NavigableArea.class, Voyage.class, VoyageEvent.class, Alert.class, AlertRule.class, Incident.class,
                AssistanceRequest.class, ChatMessage.class, SystemSetting.class, AuditLog.class, Report.class,
                SettingsSnapshot.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("serializableClasses")
    void classIsSerializableWithAFixedSerialVersionUid(Class<?> type) {
        assertTrue(Serializable.class.isAssignableFrom(type));
        assertEquals(1L, ObjectStreamClass.lookup(type).getSerialVersionUID(),
                type.getSimpleName() + " must declare serialVersionUID = 1L");
    }

    private static byte[] write(Object o) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(o);
        }
        return bytes.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static <T> T read(byte[] data) throws Exception {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data))) {
            return (T) in.readObject();
        }
    }

    private static User admin() {
        User u = new User("admin", "secret-hash", "Admin", Role.ADMINISTRATOR);
        u.setUserId(1);
        return u;
    }

    @Test
    void reportSurvivesARoundTrip() throws Exception {
        Report report = new Report("FLEET_STATUS", admin(), "from=2026-11-01", new byte[] {9, 8, 7});
        report.setReportId(4);

        Report copy = read(write(report));

        assertEquals(4, copy.getReportId());
        assertEquals("FLEET_STATUS", copy.getReportType());
        assertEquals("from=2026-11-01", copy.getParameters());
        assertEquals(report.getGeneratedAt(), copy.getGeneratedAt());
        assertArrayEquals(new byte[] {9, 8, 7}, copy.getPayload());
        assertEquals("admin", copy.getGeneratedBy().getUsername());
        assertNull(copy.getGeneratedBy().getPasswordHash(), "the hash must not end up in an exported file");
    }

    @Test
    void settingsSnapshotSurvivesARoundTrip() throws Exception {
        SettingsSnapshot snapshot = new SettingsSnapshot("before-change", admin(), new byte[] {1, 2});
        snapshot.setSnapshotId(2);

        SettingsSnapshot copy = read(write(snapshot));

        assertEquals(2, copy.getSnapshotId());
        assertEquals("before-change", copy.getName());
        assertEquals(snapshot.getCreatedAt(), copy.getCreatedAt());
        assertArrayEquals(new byte[] {1, 2}, copy.getPayload());
        assertNull(copy.getCreatedBy().getPasswordHash());
    }

    @Test
    void aFileWithADifferentSerialVersionUidIsRejected() throws Exception {
        byte[] data = write(new Report("T", admin(), null, new byte[] {1}));
        byte[] name = Report.class.getName().getBytes(StandardCharsets.UTF_8);
        int at = indexOf(data, name);
        assertTrue(at >= 0, "class name not found in the stream");
        // The 8-byte serialVersionUID follows the class name; change it from 1 to 2.
        data[at + name.length + 7] = 2;

        InvalidClassException e = assertThrows(InvalidClassException.class, () -> read(data));
        assertTrue(e.getMessage().contains("serialVersionUID"), e.getMessage());
    }

    private static int indexOf(byte[] data, byte[] pattern) {
        outer:
        for (int i = 0; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    @Test
    void aWholeVoyageWithItsRouteAndHistorySurvivesARoundTrip() throws Exception {
        Vessel vessel = new Vessel("V-Aurora", "Aurora", "Container", 500, 300, 0.25, 14, new GeoPoint(25, 55));
        Port origin = new Port("P-Dubai", "Dubai", "UAE", new GeoPoint(25.27, 55.30));
        Port destination = new Port("P-Muscat", "Muscat", "Oman", new GeoPoint(23.61, 58.59));
        Voyage voyage = new Voyage(vessel, origin, destination, admin(), LocalDateTime.of(2026, 11, 20, 8, 0));
        voyage.getRoute().add(new Waypoint(1, new GeoPoint(24.5, 56.5), false));
        voyage.getHistory().add(new VoyageEvent(voyage, admin(), com.fleetops.domain.enums.VoyageEventType.CREATED, null));

        Voyage copy = read(write(voyage));

        assertEquals("Aurora", copy.getVessel().getName());
        assertEquals(new GeoPoint(25, 55), copy.getVessel().getPosition());
        assertEquals(1, copy.getRoute().size());
        assertEquals(new GeoPoint(24.5, 56.5), copy.getRoute().get(0).getPoint());
        assertEquals(1, copy.getHistory().size());
        assertTrue(copy.getHistory().get(0).getVoyage() == copy, "the event still points to the copied voyage");
    }

    @Test
    void aRestrictedAreaStillAnswersGeometryQuestionsAfterARoundTrip() throws Exception {
        RestrictedArea area = new RestrictedArea("Zone", "", RiskLevel.MEDIUM, admin(),
                List.of(new GeoPoint(10, 50), new GeoPoint(10, 52), new GeoPoint(12, 52), new GeoPoint(12, 50)));
        assertTrue(area.contains(new GeoPoint(11, 51)));

        RestrictedArea copy = read(write(area));

        assertTrue(copy.contains(new GeoPoint(11, 51)));
        assertEquals(4, copy.getVertices().size());
    }

    @Test
    void geoPointRoundTripKeepsBothCoordinates() throws Exception {
        GeoPoint copy = read(write(new GeoPoint(26.5, 56.25)));

        assertEquals(new GeoPoint(26.5, 56.25), copy);
    }
}
