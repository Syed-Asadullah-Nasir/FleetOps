package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class JdbcPresenceRepositoryTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 28, 10, 0);

    private final TestDatabase db = TestDatabase.get();
    private JdbcPresenceRepository repository;
    private User dina;
    private User dave;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        repository = new JdbcPresenceRepository(db.databaseManager());
        dina = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        dave = TestData.saveUser(db.sessionFactory(), "dave", Role.DISPATCHER);
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    @Test
    void nothingIsRecordedAtFirst() {
        assertEquals(Optional.empty(), repository.latestDispatcherPresence());
    }

    @Test
    void theLatestPresenceOfAnyDispatcherIsGiven() {
        repository.recordPresence(dina.getUserId(), T);
        repository.recordPresence(dave.getUserId(), T.plusMinutes(5));
        repository.recordPresence(dina.getUserId(), T.plusMinutes(2));

        assertEquals(Optional.of(T.plusMinutes(5)), repository.latestDispatcherPresence());
    }

    @Test
    void onlyDispatchersCount() {
        repository.recordPresence(admin.getUserId(), T.plusHours(1));

        assertEquals(Optional.empty(), repository.latestDispatcherPresence());
    }

    @Test
    void recordingPresenceDoesNotChangeTheVersionOfTheAccount() {
        int before = new HibernateUserRepository(db.sessionFactory()).findByUsername("dina").getVersion();

        repository.recordPresence(dina.getUserId(), T);

        assertEquals(before, new HibernateUserRepository(db.sessionFactory()).findByUsername("dina").getVersion(),
                "the heartbeat must not conflict with an edit of the account (FR-83)");
    }

    @Test
    void theRepositoryNeedsAConnectionSourceAndATime() {
        assertThrows(NullPointerException.class, () -> new JdbcPresenceRepository(null));
        assertThrows(NullPointerException.class, () -> repository.recordPresence(dina.getUserId(), null));
    }
}
