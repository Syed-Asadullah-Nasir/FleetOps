package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.User;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class JdbcAuditLogRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private JdbcAuditLogRepository repository;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        repository = new JdbcAuditLogRepository(db.databaseManager());
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    @Test
    void saveInsertsAnEntryAndGivesItAnId() {
        AuditLog entry = new AuditLog(admin, AuditEntityType.SETTINGS_SNAPSHOT, 4, "RESTORE", "old", "new");

        assertSame(entry, repository.save(entry));

        assertNotEquals(0, entry.getAuditId());
        assertEquals(1, db.countUnchecked("audit_log"));
    }

    @Test
    void anEntryIsReadBackWithEverythingAndItsUserWithoutAPasswordHash() {
        LocalDateTime time = LocalDateTime.of(2026, 11, 16, 9, 30, 15);
        AuditLog entry = new AuditLog(admin, AuditEntityType.SETTINGS_SNAPSHOT, 4, "RESTORE", null, "Before trip");
        entry.setLoggedAt(time);
        repository.save(entry);

        AuditLog found = repository.findById(entry.getAuditId()).orElseThrow();

        assertEquals(AuditEntityType.SETTINGS_SNAPSHOT, found.getEntityType());
        assertEquals(4, found.getEntityId());
        assertEquals("RESTORE", found.getAction());
        assertNull(found.getOldValue());
        assertEquals("Before trip", found.getNewValue());
        assertEquals(time, found.getLoggedAt());
        assertEquals("ada", found.getUser().getUsername());
        assertNull(found.getUser().getPasswordHash());
    }

    @Test
    void findByEntityReturnsOnlyThatRecordOldestFirst() {
        AuditLog first = entry(AuditEntityType.USER, 7, "CREATE", LocalDateTime.of(2026, 11, 16, 9, 0));
        AuditLog second = entry(AuditEntityType.USER, 7, "ROLE_CHANGE", LocalDateTime.of(2026, 11, 16, 10, 0));
        entry(AuditEntityType.USER, 8, "CREATE", LocalDateTime.of(2026, 11, 16, 9, 30));
        entry(AuditEntityType.VOYAGE, 7, "OVERRIDE", LocalDateTime.of(2026, 11, 16, 9, 45));

        List<AuditLog> history = repository.findByEntity(AuditEntityType.USER, 7);

        assertEquals(List.of(first.getAuditId(), second.getAuditId()), history.stream().map(AuditLog::getAuditId).toList());
        assertTrue(repository.findByEntity(AuditEntityType.ALERT, 7).isEmpty());
    }

    @Test
    void findAllAndFindByIdForAnUnknownId() {
        entry(AuditEntityType.USER, 1, "A", LocalDateTime.of(2026, 11, 16, 9, 0));
        entry(AuditEntityType.USER, 2, "B", LocalDateTime.of(2026, 11, 16, 8, 0));

        assertEquals(List.of("B", "A"), repository.findAll().stream().map(AuditLog::getAction).toList());
        assertTrue(repository.findById(999).isEmpty());
    }

    @Test
    void anEntryCannotBeChangedOrDeleted() {
        AuditLog entry = repository.save(new AuditLog(admin, AuditEntityType.USER, 1, "CREATE", null, null));

        assertThrows(IllegalArgumentException.class, () -> repository.save(entry));
        assertThrows(UnsupportedOperationException.class, () -> repository.delete(entry.getAuditId()));
        assertEquals(1, db.countUnchecked("audit_log"));
    }

    @Test
    void anEntryNeedsASavedUser() {
        assertThrows(IllegalArgumentException.class,
                () -> repository.save(new AuditLog(null, AuditEntityType.USER, 1, "CREATE", null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> repository.save(new AuditLog(new User(), AuditEntityType.USER, 1, "CREATE", null, null)));
        assertEquals(0, db.countUnchecked("audit_log"));
    }

    @Test
    void anEntryIsRolledBackWithItsTransaction() throws SQLException {
        DatabaseManager manager = db.databaseManager();
        manager.begin();
        repository.save(new AuditLog(admin, AuditEntityType.USER, 1, "CREATE", null, null));
        assertEquals(1, repository.findAll().size(), "visible inside the transaction");

        manager.rollback();

        assertEquals(0, db.countUnchecked("audit_log"));
    }

    @Test
    void findRecentGivesTheNewestEntriesFirstWithAnOptionalKindAndALimit() {
        entry(AuditEntityType.USER, 1, "CREATE", LocalDateTime.of(2026, 11, 16, 9, 0));
        AuditLog newest = entry(AuditEntityType.VOYAGE, 2, "OVERRIDE", LocalDateTime.of(2026, 11, 16, 11, 0));
        AuditLog middle = entry(AuditEntityType.USER, 3, "ROLE_CHANGE", LocalDateTime.of(2026, 11, 16, 10, 0));

        assertEquals(List.of(newest.getAuditId(), middle.getAuditId()),
                repository.findRecent(null, 2).stream().map(AuditLog::getAuditId).toList());
        assertEquals(List.of("ROLE_CHANGE", "CREATE"),
                repository.findRecent(AuditEntityType.USER, 10).stream().map(AuditLog::getAction).toList());
        assertEquals("ada", repository.findRecent(null, 1).get(0).getUser().getUsername());
        assertThrows(IllegalArgumentException.class, () -> repository.findRecent(null, 0));
    }

    private AuditLog entry(AuditEntityType type, int id, String action, LocalDateTime time) {
        AuditLog entry = new AuditLog(admin, type, id, action, null, null);
        entry.setLoggedAt(time);
        return repository.save(entry);
    }

    @Test
    void theRepositoryNeedsAConnectionSource() {
        assertThrows(NullPointerException.class, () -> new JdbcAuditLogRepository(null));
    }
}
