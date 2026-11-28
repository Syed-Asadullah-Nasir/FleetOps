package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.jdbc.DatabaseManager;
import com.fleetops.repository.jdbc.JdbcAuditLogRepository;
import com.fleetops.repository.jdbc.JdbcReportRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.repository.jdbc.JdbcUnitOfWork;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.auth.UserService;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The audit hooks of row 15 on the real repositories and schema (NFR-13, NFR-07): account changes through
 * Hibernate, snapshot restores through JDBC, and the rollback of the change when its audit entry cannot be
 * written.
 */
@Tag("integration")
class AuditIntegrationTest {

    private static final String RESERVE = "fuel.reserve.min.t";

    private final TestDatabase db = TestDatabase.get();
    private final PasswordHasher hasher = new PasswordHasher(4);
    private AuthService auth;
    private User admin;
    private HibernateUserRepository users;
    private FailingHibernateAudit hibernateAudit;
    private FailingJdbcAudit jdbcAudit;
    private AuditService hibernateAuditService;
    private UserService userService;
    private JdbcSettingsRepository settings;
    private SettingsService settingsService;

    /** The real Hibernate audit repository that can be told to fail. */
    private static final class FailingHibernateAudit extends HibernateAuditLogRepository {
        boolean fail;

        FailingHibernateAudit(SessionFactory sessionFactory) {
            super(sessionFactory);
        }

        @Override
        public AuditLog save(AuditLog entry) {
            if (fail) {
                throw new FleetOpsException("The audit entry could not be saved because of a database problem.");
            }
            return super.save(entry);
        }
    }

    /** The real JDBC audit repository that can be told to fail. */
    private static final class FailingJdbcAudit extends JdbcAuditLogRepository {
        boolean fail;

        FailingJdbcAudit(DatabaseManager db) {
            super(db);
        }

        @Override
        public AuditLog save(AuditLog entry) {
            if (fail) {
                throw new FleetOpsException("The audit entry could not be saved because of a database problem.");
            }
            return super.save(entry);
        }
    }

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);

        users = new HibernateUserRepository(db.sessionFactory());
        hibernateAudit = new FailingHibernateAudit(db.sessionFactory());
        hibernateAuditService = new AuditService(hibernateAudit, auth);
        userService = new UserService(users, hasher, auth, hibernateAuditService,
                new HibernateUnitOfWork(db.sessionFactory()));

        DatabaseManager manager = db.databaseManager();
        settings = new JdbcSettingsRepository(manager);
        jdbcAudit = new FailingJdbcAudit(manager);
        settingsService = new SettingsService(settings, new JdbcReportRepository(manager), new JdbcUnitOfWork(manager),
                auth, new AuditService(jdbcAudit, auth));
    }

    // ----- account changes (Hibernate) -----

    @Test
    void everyAccountChangeIsInTheHistoryWithTheAdministratorAndTheTime() {
        User created = userService.createUser(new User("dina", "x", "Dina Dispatcher", Role.DISPATCHER), "dina-pw");
        int id = created.getUserId();
        userService.updateUser(id, "dina2", "Dina Two");
        userService.changeRole(id, Role.VESSEL_OPERATOR);
        userService.deactivate(id);
        userService.activate(id);

        List<AuditLog> history = hibernateAuditService.history(AuditEntityType.USER, id);

        assertEquals(List.of("CREATE", "UPDATE", "ROLE_CHANGE", "DEACTIVATE", "ACTIVATE"),
                history.stream().map(AuditLog::getAction).toList());
        assertEquals("DISPATCHER", history.get(0).getNewValue());
        assertEquals("DISPATCHER", history.get(2).getOldValue());
        assertEquals("VESSEL_OPERATOR", history.get(2).getNewValue());
        assertEquals("ACTIVE", history.get(3).getOldValue());
        assertEquals("INACTIVE", history.get(3).getNewValue());
        assertEquals("INACTIVE", history.get(4).getOldValue());
        assertEquals("ACTIVE", history.get(4).getNewValue());
        assertEquals("dina (Dina Dispatcher)", history.get(1).getOldValue());
        assertEquals("dina2 (Dina Two)", history.get(1).getNewValue());
        history.forEach(entry -> {
            assertEquals(admin.getUserId(), entry.getUser().getUserId());
            assertNotNull(entry.getLoggedAt());
        });
    }

    @Test
    void noPasswordOrHashReachesTheAuditLog() {
        User created = userService.createUser(new User("sara", "x", "Sara", Role.DISPATCHER), "very-secret-pw");
        String hash = users.findByUsername("sara").getPasswordHash();

        for (AuditLog entry : hibernateAudit.findAll()) {
            for (String text : new String[] {entry.getAction(), entry.getOldValue(), entry.getNewValue()}) {
                assertFalse(text != null && (text.contains("very-secret-pw") || text.contains(hash)), text);
            }
        }
        assertEquals(1, hibernateAudit.findByEntity(AuditEntityType.USER, created.getUserId()).size());
    }

    @Test
    void anAccountChangeIsRolledBackIfItsAuditEntryCannotBeWritten() {
        User dina = userService.createUser(new User("dina", "x", "Dina", Role.DISPATCHER), "dina-pw");
        int entriesBefore = db.countUnchecked("audit_log");
        hibernateAudit.fail = true;

        assertThrows(FleetOpsException.class, () -> userService.changeRole(dina.getUserId(), Role.ADMINISTRATOR));
        assertThrows(FleetOpsException.class, () -> userService.deactivate(dina.getUserId()));
        assertThrows(FleetOpsException.class,
                () -> userService.createUser(new User("omar", "x", "Omar", Role.VESSEL_OPERATOR), "omar-pw"));

        User stored = users.findById(dina.getUserId()).orElseThrow();
        assertEquals(Role.DISPATCHER, stored.getRole());
        assertTrue(stored.isActive());
        assertNull(users.findByUsername("omar"), "the new account was rolled back too");
        assertEquals(entriesBefore, db.countUnchecked("audit_log"));
    }

    @Test
    void aRefusedAccountChangeLeavesNoEntry() {
        int before = db.countUnchecked("audit_log");

        assertThrows(FleetOpsException.class, () -> userService.deactivate(admin.getUserId()));

        assertEquals(before, db.countUnchecked("audit_log"));
    }

    @Test
    void onlyTheAdministratorMayReadTheHistory() {
        User dina = userService.createUser(new User("dina", "x", "Dina", Role.DISPATCHER), "dina-pw");
        when(auth.currentUser()).thenReturn(users.findById(dina.getUserId()).orElseThrow());

        assertThrows(AccessDeniedException.class,
                () -> hibernateAuditService.history(AuditEntityType.USER, dina.getUserId()));
    }

    // ----- snapshot restores (JDBC) -----

    private void seedSettings() {
        settings.save(new SystemSetting(RESERVE, "120", admin));
        settings.saveRule(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.WARNING, admin));
    }

    private void changeReserve() {
        SystemSetting reserve = settings.get(RESERVE);
        reserve.setValue("999");
        settings.save(reserve);
    }

    @Test
    void aRestoreFromTheDatabaseIsInTheHistoryOfTheSnapshot() {
        seedSettings();
        SettingsSnapshot snapshot = settingsService.saveSnapshot("Before the trip");
        changeReserve();

        settingsService.restoreSnapshot(snapshot.getSnapshotId(), true);

        List<AuditLog> history = hibernateAuditService.history(AuditEntityType.SETTINGS_SNAPSHOT,
                snapshot.getSnapshotId());
        assertEquals(1, history.size(), "written through JDBC and read back through Hibernate");
        assertEquals("RESTORE", history.get(0).getAction());
        assertEquals("Before the trip", history.get(0).getNewValue());
        assertEquals(admin.getUserId(), history.get(0).getUser().getUserId());
        assertNotNull(history.get(0).getLoggedAt());
        assertEquals("120", settings.get(RESERVE).getValue());
    }

    @Test
    void aRestoreFromAFileIsLoggedWithIdZero(@TempDir Path folder) {
        seedSettings();
        SettingsSnapshot snapshot = settingsService.saveSnapshot("From a file");
        Path file = folder.resolve("settings.fleetops");
        settingsService.exportSnapshot(snapshot.getSnapshotId(), file);
        changeReserve();

        settingsService.restoreFromFile(file, true);

        List<AuditLog> history = jdbcAudit.findByEntity(AuditEntityType.SETTINGS_SNAPSHOT,
                SettingsService.FILE_SNAPSHOT_ID);
        assertEquals(1, history.size());
        assertEquals("RESTORE_FILE", history.get(0).getAction());
        assertEquals("From a file", history.get(0).getNewValue());
        assertEquals(0, jdbcAudit.findByEntity(AuditEntityType.SETTINGS_SNAPSHOT, snapshot.getSnapshotId()).size());
    }

    @Test
    void aRestoreIsRolledBackIfItsAuditEntryCannotBeWritten() {
        seedSettings();
        SettingsSnapshot snapshot = settingsService.saveSnapshot("Before the trip");
        changeReserve();
        jdbcAudit.fail = true;

        assertThrows(FleetOpsException.class, () -> settingsService.restoreSnapshot(snapshot.getSnapshotId(), true));

        assertEquals("999", settings.get(RESERVE).getValue(), "the settings written before the failure are undone");
        assertEquals(0, db.countUnchecked("audit_log"));
    }

    @Test
    void anUnconfirmedOrRefusedRestoreLeavesNoEntry() {
        seedSettings();
        SettingsSnapshot snapshot = settingsService.saveSnapshot("kept");

        assertThrows(FleetOpsException.class, () -> settingsService.restoreSnapshot(snapshot.getSnapshotId(), false));
        assertThrows(FleetOpsException.class, () -> settingsService.restoreSnapshot(9999, true));
        when(auth.currentUser()).thenReturn(TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER));
        assertThrows(AccessDeniedException.class,
                () -> settingsService.restoreSnapshot(snapshot.getSnapshotId(), true));

        assertEquals(0, db.countUnchecked("audit_log"));
    }
}
