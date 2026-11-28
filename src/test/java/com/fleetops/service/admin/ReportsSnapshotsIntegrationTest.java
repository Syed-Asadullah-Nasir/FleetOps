package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateIncidentRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.DatabaseManager;
import com.fleetops.repository.jdbc.JdbcAuditLogRepository;
import com.fleetops.repository.jdbc.JdbcReportRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.repository.jdbc.JdbcUnitOfWork;
import com.fleetops.service.auth.AuthService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reports and settings snapshots on the real repositories and schema: the serialized blob goes into the
 * database and comes back (FR-62, FR-63), a restore is one JDBC transaction (NFR-07), and a rejected file
 * leaves the stored data unchanged (FR-65).
 */
@Tag("integration")
class ReportsSnapshotsIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private JdbcSettingsRepository settings;
    private JdbcReportRepository reports;
    private ReportService reportService;
    private SettingsService settingsService;
    private User admin;
    private Voyage voyage;
    private DatabaseManager manager;
    private FailingSettings failingSettings;

    /** The real settings repository that can be told to fail when a rule is saved. */
    private static final class FailingSettings extends JdbcSettingsRepository {
        boolean failOnRule;

        FailingSettings(DatabaseManager db) {
            super(db);
        }

        @Override
        public void saveRule(AlertRule rule) {
            if (failOnRule) {
                throw new FleetOpsException("The alert rule could not be saved because of a database problem.");
            }
            super.saveRule(rule);
        }
    }

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        manager = db.databaseManager();
        failingSettings = new FailingSettings(manager);
        settings = failingSettings;
        reports = new JdbcReportRepository(manager);
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        Vessel vessel = TestData.saveVessel(db.sessionFactory(), "Aurora");
        Port origin = TestData.savePort(db.sessionFactory(), "Kuwait");
        Port destination = TestData.savePort(db.sessionFactory(), "Dubai");
        voyage = TestData.saveVoyage(db.sessionFactory(), vessel, origin, destination, admin);

        AuthService auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);
        reportService = new ReportService(reports, new HibernateVoyageRepository(db.sessionFactory()),
                new HibernateAlertRepository(db.sessionFactory()), new HibernateIncidentRepository(db.sessionFactory()),
                auth);
        settingsService = new SettingsService(settings, reports, new JdbcUnitOfWork(manager), auth,
                new AuditService(new JdbcAuditLogRepository(manager), auth));
    }

    @Test
    void reportBlobGoesIntoTheDatabaseAndComesBack() {
        Report report = reportService.generate(ReportService.TYPE_VOYAGE,
                Map.of(ReportService.PARAM_VOYAGE_ID, String.valueOf(voyage.getVoyageId())));
        reportService.saveReport(report);

        Report loaded = reportService.loadReport(report.getReportId());

        assertArrayEquals(report.getPayload(), loaded.getPayload());
        assertEquals("Full ada", loaded.getGeneratedBy().getFullName());
        ReportData data = reportService.open(loaded);
        assertEquals("V-Aurora Aurora", data.getVoyages().get(0).getVessel());
        assertEquals("Kuwait", data.getVoyages().get(0).getOrigin());
        assertEquals(List.of(loaded), reportService.listReports());
    }

    @Test
    void periodWithoutVoyagesIsSavedAndOpenedAsANoDataReport() {
        Report report = reportService.generate(ReportService.TYPE_PERIOD,
                Map.of(ReportService.PARAM_FROM, "2025-01-01", ReportService.PARAM_TO, "2025-01-31"));
        reportService.saveReport(report);

        ReportData data = reportService.open(reportService.loadReport(report.getReportId()));

        assertTrue(data.isNoData());
        assertTrue(data.getMessage().startsWith("There is no data"));
    }

    @Test
    void periodReportFindsTheStoredVoyageByItsDepartureDay() {
        // the test voyage departs on 2026-11-20
        ReportData hit = reportService.open(reportService.generate(ReportService.TYPE_PERIOD,
                Map.of(ReportService.PARAM_FROM, "2026-11-20", ReportService.PARAM_TO, "2026-11-20")));
        ReportData miss = reportService.open(reportService.generate(ReportService.TYPE_PERIOD,
                Map.of(ReportService.PARAM_FROM, "2026-11-21", ReportService.PARAM_TO, "2026-11-30")));
        assertEquals(1, hit.getVoyages().size());
        assertTrue(miss.isNoData());
    }

    @Test
    void reportFileRoundTripLeavesTheDatabaseAlone(@TempDir Path folder) {
        Report report = reportService.generate(ReportService.TYPE_VOYAGE,
                Map.of(ReportService.PARAM_VOYAGE_ID, String.valueOf(voyage.getVoyageId())));
        Path file = folder.resolve("voyage.fleetops");
        reportService.exportReport(report, file);

        assertEquals(reportService.open(report).getTitle(), reportService.importReport(file).getTitle());
        assertEquals(0, db.countUnchecked("reports"));
    }

    @Test
    void snapshotIsStoredExportedAndRestoredThroughTheDatabase(@TempDir Path folder) throws IOException {
        settings.save(new SystemSetting("fuel.reserve.min.t", "120", admin));
        settings.saveRule(new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 8.0, true, AlertSeverity.WARNING, admin));
        SettingsSnapshot snapshot = settingsService.saveSnapshot("before");
        Path file = folder.resolve("settings.fleetops");
        settingsService.exportSnapshot(snapshot.getSnapshotId(), file);
        assertArrayEquals(settingsService.listSnapshots().get(0).getPayload(), Files.readAllBytes(file));

        changeSettings();
        settingsService.restoreSnapshot(snapshot.getSnapshotId(), true);
        assertRestored();

        changeSettings();
        settingsService.restoreFromFile(file, true);
        assertRestored();
        assertEquals(1, db.countUnchecked("settings_snapshots"));
    }

    @Test
    void aFailureInTheMiddleOfARestoreRollsBackTheWholeDatabaseChange() {
        settings.save(new SystemSetting("fuel.reserve.min.t", "120", admin));
        settings.saveRule(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.WARNING, admin));
        SettingsSnapshot snapshot = settingsService.saveSnapshot("before");
        changeSettings();
        failingSettings.failOnRule = true;

        assertThrows(FleetOpsException.class, () -> settingsService.restoreSnapshot(snapshot.getSnapshotId(), true));

        failingSettings.failOnRule = false;
        assertEquals("999", settingsService.getSetting("fuel.reserve.min.t"), "the setting write was rolled back");
        assertFalse(manager.isInTransaction());
    }

    @Test
    void corruptAndOtherVersionFilesLeaveTheDatabaseUnchanged(@TempDir Path folder) throws IOException {
        settings.save(new SystemSetting("fuel.reserve.min.t", "120", admin));
        SettingsSnapshot snapshot = settingsService.saveSnapshot("before");
        changeSettings();
        Path corrupt = folder.resolve("corrupt.fleetops");
        Files.write(corrupt, "not a snapshot".getBytes(StandardCharsets.UTF_8));
        Path other = folder.resolve("other.fleetops");
        Files.write(other, SerialCodecTest.withOtherVersionId(snapshot.getPayload(),
                com.fleetops.domain.model.SettingsData.class));

        FleetOpsException damaged = assertThrows(FleetOpsException.class,
                () -> settingsService.restoreFromFile(corrupt, true));
        FleetOpsException incompatible = assertThrows(FleetOpsException.class,
                () -> settingsService.restoreFromFile(other, true));

        assertTrue(damaged.getMessage().contains("damaged"));
        assertTrue(incompatible.getMessage().contains("incompatible version"));
        assertEquals("999", settingsService.getSetting("fuel.reserve.min.t"));
        assertEquals(1, db.countUnchecked("settings_snapshots"));
    }

    private void changeSettings() {
        SystemSetting reserve = settings.get("fuel.reserve.min.t");
        reserve.setValue("999");
        settings.save(reserve);
        for (AlertRule rule : settings.getRules()) {
            rule.setEnabled(false);
            rule.setThreshold(rule.getAlertType() == AlertType.APPROACHING_RESTRICTED_AREA ? 99.0 : null);
            settings.saveRule(rule);
        }
    }

    private void assertRestored() {
        assertEquals("120", settingsService.getSetting("fuel.reserve.min.t"));
        AlertRule approach = settings.getRules().stream()
                .filter(r -> r.getAlertType() == AlertType.APPROACHING_RESTRICTED_AREA).findFirst().orElseThrow();
        assertEquals(8.0, approach.getThreshold());
        assertTrue(approach.isEnabled());
    }
}
