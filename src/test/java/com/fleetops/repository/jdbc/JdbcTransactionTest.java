package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** NFR-07 (one transaction over several tables) and NFR-12 (parameterized SQL) for the JDBC repositories. */
@Tag("integration")
class JdbcTransactionTest {

    private final TestDatabase db = TestDatabase.get();
    private DatabaseManager manager;
    private JdbcReportRepository reports;
    private JdbcSettingsRepository settings;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        manager = db.databaseManager();
        reports = new JdbcReportRepository(manager);
        settings = new JdbcSettingsRepository(manager);
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    private void saveSnapshotWithSettingsAndRule() {
        reports.saveSnapshot(new SettingsSnapshot("snap", admin, new byte[] {1}));
        settings.save(new SystemSetting("fuel.reserve.t", "20", admin));
        settings.saveRule(new AlertRule(AlertType.LOW_FUEL, 10.0, true, AlertSeverity.WARNING, admin));
    }

    @Test
    void commitSavesChangesToSeveralTablesTogether() throws SQLException {
        manager.begin();
        saveSnapshotWithSettingsAndRule();
        reports.saveReport(new Report("R", admin, null, new byte[] {2}));
        assertEquals(0, db.countUnchecked("settings_snapshots"), "nothing is visible before the commit");

        manager.commit();

        assertEquals(1, db.countUnchecked("settings_snapshots"));
        assertEquals(1, db.countUnchecked("system_settings"));
        assertEquals(1, db.countUnchecked("alert_rules"));
        assertEquals(1, db.countUnchecked("reports"));
    }

    @Test
    void rollbackDiscardsChangesToAllTables() throws SQLException {
        manager.begin();
        saveSnapshotWithSettingsAndRule();
        reports.saveReport(new Report("R", admin, null, new byte[] {2}));

        manager.rollback();

        assertEquals(0, db.countUnchecked("settings_snapshots"));
        assertEquals(0, db.countUnchecked("system_settings"));
        assertEquals(0, db.countUnchecked("alert_rules"));
        assertEquals(0, db.countUnchecked("reports"));
        assertFalse(manager.isInTransaction());
    }

    @Test
    void aFailureInTheMiddleLeavesNothingBehindAfterRollback() throws SQLException {
        manager.begin();
        reports.saveReport(new Report("OK", admin, null, new byte[] {1}));

        assertThrows(FleetOpsException.class,
                () -> reports.saveReport(new Report("T".repeat(41), admin, null, new byte[] {1})));
        assertTrue(manager.isInTransaction(), "the repository leaves ending the transaction to its owner");
        manager.rollback();

        assertEquals(0, db.countUnchecked("reports"));
    }

    @Test
    void withoutATransactionEachCallCommitsOnItsOwn() {
        saveSnapshotWithSettingsAndRule();

        assertEquals(1, db.countUnchecked("settings_snapshots"));
        assertEquals(1, db.countUnchecked("system_settings"));
        assertEquals(1, db.countUnchecked("alert_rules"));
        assertFalse(manager.isInTransaction());
    }

    @Test
    void jdbcRepositoriesNeverUseAnUnpreparedStatement() throws IOException {
        // NFR-12: every JDBC statement is a PreparedStatement with parameters.
        Path dir = Path.of("src/main/java/com/fleetops/repository/jdbc");
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                assertFalse(source.contains(".createStatement("), file + " uses a plain Statement");
                assertFalse(source.contains(".executeQuery(\"") || source.contains(".executeUpdate(\""),
                        file + " runs SQL text directly");
            }
        }
    }
}
