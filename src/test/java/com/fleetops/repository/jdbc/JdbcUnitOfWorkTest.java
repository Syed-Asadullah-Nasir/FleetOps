package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tests of {@link JdbcUnitOfWork}: several JDBC repositories commit or roll back together (NFR-07). */
@Tag("integration")
class JdbcUnitOfWorkTest {

    private final TestDatabase db = TestDatabase.get();
    private DatabaseManager manager;
    private JdbcUnitOfWork work;
    private JdbcReportRepository reports;
    private JdbcSettingsRepository settings;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        manager = db.databaseManager();
        work = new JdbcUnitOfWork(manager);
        reports = new JdbcReportRepository(manager);
        settings = new JdbcSettingsRepository(manager);
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    @Test
    void successCommitsEveryTableAndReturnsTheResult() {
        String result = work.inTransaction(() -> {
            settings.save(new SystemSetting("fuel.reserve.min.t", "20", admin));
            reports.saveReport(new Report("R", admin, null, new byte[] {1}));
            assertTrue(manager.isInTransaction());
            return "done";
        });

        assertEquals("done", result);
        assertFalse(manager.isInTransaction());
        assertEquals(1, db.countUnchecked("system_settings"));
        assertEquals(1, db.countUnchecked("reports"));
    }

    @Test
    void aFailureRollsBackEverythingAndRethrows() {
        FleetOpsException e = assertThrows(FleetOpsException.class, () -> work.inTransaction(() -> {
            settings.save(new SystemSetting("fuel.reserve.min.t", "20", admin));
            reports.saveReport(new Report("T".repeat(41), admin, null, new byte[] {1}));   // type too long
            return null;
        }));

        assertNotNullMessage(e);
        assertFalse(manager.isInTransaction());
        assertEquals(0, db.countUnchecked("system_settings"));
        assertEquals(0, db.countUnchecked("reports"));
    }

    @Test
    void anExceptionFromTheWorkRollsBack() {
        assertThrows(IllegalStateException.class, () -> work.inTransaction(() -> {
            settings.save(new SystemSetting("fuel.reserve.min.t", "20", admin));
            throw new IllegalStateException("stop");
        }));

        assertEquals(0, db.countUnchecked("system_settings"));
        assertFalse(manager.isInTransaction());
    }

    @Test
    void anInnerUnitJoinsTheOuterOne() {
        assertThrows(IllegalStateException.class, () -> work.inTransaction(() -> {
            work.inTransaction(() -> settings.save(new SystemSetting("a", "1", admin)));
            assertEquals(0, db.countUnchecked("system_settings"), "the inner unit does not commit");
            throw new IllegalStateException("stop");
        }));

        assertEquals(0, db.countUnchecked("system_settings"));
    }

    @Test
    void afterCommitActionsRunOnlyAfterACommit() {
        List<String> log = new ArrayList<>();
        work.inTransaction(() -> {
            work.afterCommit(() -> log.add("committed rows: " + db.countUnchecked("system_settings")));
            settings.save(new SystemSetting("a", "1", admin));
            assertTrue(log.isEmpty());
            return null;
        });
        assertEquals(List.of("committed rows: 1"), log);

        assertThrows(IllegalStateException.class, () -> work.inTransaction(() -> {
            work.afterCommit(() -> log.add("must not run"));
            throw new IllegalStateException("stop");
        }));
        assertEquals(1, log.size());

        work.afterCommit(() -> log.add("outside"));
        assertEquals(List.of("committed rows: 1", "outside"), log, "outside a unit the action runs at once");
    }

    @Test
    void aFailingAfterCommitActionDoesNotUndoTheCommit() {
        work.inTransaction(() -> {
            settings.save(new SystemSetting("a", "1", admin));
            work.afterCommit(() -> {
                throw new IllegalStateException("listener failed");
            });
            return null;
        });
        assertEquals(1, db.countUnchecked("system_settings"));
    }

    private static void assertNotNullMessage(FleetOpsException e) {
        assertTrue(e.getMessage() != null && !e.getMessage().isBlank());
    }
}
