package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class JdbcReportRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private JdbcReportRepository repository;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        repository = new JdbcReportRepository(db.databaseManager());
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    private Report report(String type, byte[] payload) {
        return new Report(type, admin, "from=2026-11-01;to=2026-11-14", payload);
    }

    @Test
    void saveReportAssignsAnIdAndStoresEverything() {
        Report report = report("VOYAGE_REPORT", new byte[] {1, 2, 3});

        repository.saveReport(report);

        assertNotEquals(0, report.getReportId());
        Report loaded = repository.findById(report.getReportId()).orElseThrow();
        assertEquals("VOYAGE_REPORT", loaded.getReportType());
        assertEquals("from=2026-11-01;to=2026-11-14", loaded.getParameters());
        assertArrayEquals(new byte[] {1, 2, 3}, loaded.getPayload());
        // DATETIME keeps whole seconds and the database may round, so allow up to one second.
        assertTrue(Duration.between(report.getGeneratedAt(), loaded.getGeneratedAt()).abs()
                .compareTo(Duration.ofSeconds(1)) <= 0, loaded.getGeneratedAt().toString());
    }

    @Test
    void theGeneratingUserIsLoadedWithoutThePasswordHash() {
        Report report = report("VOYAGE_REPORT", new byte[] {1});
        repository.saveReport(report);

        User by = repository.findById(report.getReportId()).orElseThrow().getGeneratedBy();

        assertEquals("ada", by.getUsername());
        assertEquals("Full ada", by.getFullName());
        assertEquals(Role.ADMINISTRATOR, by.getRole());
        assertEquals(admin.getUserId(), by.getUserId());
        assertTrue(by.isActive());
        assertNull(by.getPasswordHash());
    }

    @Test
    void everyByteValueSurvivesTheRoundTrip() {
        byte[] all = new byte[256];
        for (int i = 0; i < 256; i++) {
            all[i] = (byte) i;
        }
        Report report = report("BINARY", all);

        repository.saveReport(report);

        assertArrayEquals(all, repository.findById(report.getReportId()).orElseThrow().getPayload());
    }

    @Test
    void aSerializedObjectCanBeStoredAndRestored() throws Exception {
        Map<String, Object> data = new HashMap<>(Map.of("vessels", 12, "alerts", List.of("A", "B")));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(data);
        }
        Report report = report("FLEET", bytes.toByteArray());
        repository.saveReport(report);

        byte[] stored = repository.findById(report.getReportId()).orElseThrow().getPayload();

        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(stored))) {
            assertEquals(data, in.readObject());
        }
    }

    @Test
    void saveReturnsTheSameObjectAndUpdatesASavedReport() {
        Report report = report("OLD", new byte[] {1});
        assertSame(report, repository.save(report));

        report.setReportType("NEW");
        report.setPayload(new byte[] {9, 9});
        repository.save(report);

        assertEquals(1, db.countUnchecked("reports"));
        Report loaded = repository.findById(report.getReportId()).orElseThrow();
        assertEquals("NEW", loaded.getReportType());
        assertArrayEquals(new byte[] {9, 9}, loaded.getPayload());
    }

    @Test
    void updatingAReportThatNoLongerExistsIsReported() {
        Report report = report("GONE", new byte[] {1});
        report.setReportId(999);

        assertThrows(FleetOpsException.class, () -> repository.save(report));
    }

    @Test
    void findAllIsOrderedByIdAndEmptyWhenThereAreNoReports() {
        assertTrue(repository.findAll().isEmpty());
        Report a = report("A", new byte[] {1});
        Report b = report("B", new byte[] {2});
        repository.saveReport(a);
        repository.saveReport(b);

        List<Report> all = repository.findAll();

        assertEquals(List.of("A", "B"), all.stream().map(Report::getReportType).toList());
        assertTrue(repository.findById(999).isEmpty());
    }

    @Test
    void deleteRemovesTheReportAndIgnoresUnknownIds() {
        Report report = report("A", new byte[] {1});
        repository.saveReport(report);

        repository.delete(999);
        assertEquals(1, db.countUnchecked("reports"));
        repository.delete(report.getReportId());

        assertEquals(0, db.countUnchecked("reports"));
    }

    @Test
    void aReportNeedsASavedUser() {
        Report noUser = new Report("X", null, null, new byte[] {1});
        Report unsavedUser = new Report("X", new User("new", "h", "New", Role.DISPATCHER), null, new byte[] {1});

        assertThrows(IllegalArgumentException.class, () -> repository.saveReport(noUser));
        assertThrows(IllegalArgumentException.class, () -> repository.saveReport(unsavedUser));
        assertEquals(0, db.countUnchecked("reports"));
    }

    @Test
    void aDatabaseErrorBecomesAFleetOpsExceptionWithTheCause() {
        Report tooLong = report("T".repeat(41), new byte[] {1});

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> repository.saveReport(tooLong));

        assertTrue(e.getMessage().contains("database problem"), e.getMessage());
        assertTrue(e.getCause() instanceof SQLException);
        assertFalse(e.getMessage().contains("SQL"), "no technical details in the user message");
    }

    @Test
    void inputIsStoredAsDataAndNeverRunAsSql() {
        Report evil = report("x'; DROP TABLE reports; --", new byte[] {1});
        evil.setParameters("' OR '1'='1");

        repository.saveReport(evil);

        Report loaded = repository.findById(evil.getReportId()).orElseThrow();
        assertEquals("x'; DROP TABLE reports; --", loaded.getReportType());
        assertEquals("' OR '1'='1", loaded.getParameters());
    }

    @Test
    void snapshotsAreSavedFoundAndListed() {
        SettingsSnapshot first = new SettingsSnapshot("before change", admin, new byte[] {1, 2});
        SettingsSnapshot second = new SettingsSnapshot("after change", admin, new byte[] {3});

        repository.saveSnapshot(first);
        repository.saveSnapshot(second);

        assertNotEquals(0, first.getSnapshotId());
        SettingsSnapshot loaded = repository.findSnapshot(first.getSnapshotId()).orElseThrow();
        assertEquals("before change", loaded.getName());
        assertArrayEquals(new byte[] {1, 2}, loaded.getPayload());
        assertEquals("ada", loaded.getCreatedBy().getUsername());
        assertNull(loaded.getCreatedBy().getPasswordHash());
        assertEquals(List.of("before change", "after change"),
                repository.findAllSnapshots().stream().map(SettingsSnapshot::getName).toList());
        assertTrue(repository.findSnapshot(999).isEmpty());
    }

    @Test
    void aSavedSnapshotIsUpdatedInPlace() {
        SettingsSnapshot snapshot = new SettingsSnapshot("v1", admin, new byte[] {1});
        repository.saveSnapshot(snapshot);

        snapshot.setName("v2");
        snapshot.setPayload(new byte[] {7});
        snapshot.setCreatedAt(LocalDateTime.of(2026, 11, 14, 12, 0));
        repository.saveSnapshot(snapshot);

        assertEquals(1, db.countUnchecked("settings_snapshots"));
        SettingsSnapshot loaded = repository.findSnapshot(snapshot.getSnapshotId()).orElseThrow();
        assertEquals("v2", loaded.getName());
        assertEquals(LocalDateTime.of(2026, 11, 14, 12, 0), loaded.getCreatedAt());
    }

    @Test
    void snapshotErrorsAndMissingUsersAreHandled() {
        SettingsSnapshot noUser = new SettingsSnapshot("x", null, new byte[] {1});
        SettingsSnapshot gone = new SettingsSnapshot("x", admin, new byte[] {1});
        gone.setSnapshotId(999);
        SettingsSnapshot tooLong = new SettingsSnapshot("N".repeat(101), admin, new byte[] {1});

        assertThrows(IllegalArgumentException.class, () -> repository.saveSnapshot(noUser));
        assertThrows(FleetOpsException.class, () -> repository.saveSnapshot(gone));
        assertThrows(FleetOpsException.class, () -> repository.saveSnapshot(tooLong));
        assertThrows(NullPointerException.class, () -> repository.saveSnapshot(null));
        assertThrows(NullPointerException.class, () -> repository.saveReport(null));
        assertThrows(NullPointerException.class, () -> repository.findById(null));
        assertThrows(NullPointerException.class, () -> repository.delete(null));
        assertThrows(NullPointerException.class, () -> new JdbcReportRepository(null));
    }
}
