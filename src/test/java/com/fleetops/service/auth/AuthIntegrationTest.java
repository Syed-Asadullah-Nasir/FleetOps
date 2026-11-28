package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import com.fleetops.testsupport.MutableClock;
import java.sql.SQLException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** AuthService and UserService on the real Hibernate repository and the real schema (H2). */
@Tag("integration")
class AuthIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private final PasswordHasher hasher = new PasswordHasher(4);
    private HibernateUserRepository users;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        users = new HibernateUserRepository(db.sessionFactory());
        users.save(new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR));
    }

    private UserService newUserService(AuthService auth) {
        AuditService audit = new AuditService(new HibernateAuditLogRepository(db.sessionFactory()), auth);
        return new UserService(users, hasher, auth, audit, new HibernateUnitOfWork(db.sessionFactory()));
    }

    /** One clock for every service in a test, so a "restart" keeps the time and no real time passes. */
    private final MutableClock clock = new MutableClock(LocalDateTime.of(2026, 3, 2, 9, 0));

    private AuthService newAuthService() {
        return new AuthService(users, hasher, clock);
    }

    @Test
    void anAdministratorCreatesAnAccountThatCanThenLogInAfterARestart() {
        AuthService auth = newAuthService();
        UserService service = newUserService(auth);
        auth.login("ada", "ada-pw");

        service.createUser(new User("dina", "x", "Dina Dispatcher", Role.DISPATCHER), "dina-pw");

        User stored = users.findByUsername("dina");
        assertNotNull(stored);
        assertEquals(Role.DISPATCHER, stored.getRole());
        assertTrue(stored.getPasswordHash().startsWith("pbkdf2_sha256$"));
        assertFalse(stored.getPasswordHash().contains("dina-pw"));
        AuthService afterRestart = newAuthService();
        assertEquals("Dina Dispatcher", afterRestart.login("dina", "dina-pw").getFullName());
    }

    @Test
    void theBlockAfterFiveWrongPasswordsSurvivesARestart() {
        AuthService before = newAuthService();
        for (int i = 0; i < AuthService.MAX_FAILED_ATTEMPTS; i++) {
            assertThrows(AuthenticationException.class, () -> before.login("ada", "wrong"));
        }
        assertTrue(users.findByUsername("ada").isLocked(clock.localNow()));

        AuthService afterRestart = newAuthService();
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> afterRestart.login("ada", "ada-pw"));

        assertTrue(e.getMessage().contains("blocked"), e.getMessage());
    }

    @Test
    void theFailureCountIsKeptInTheDatabaseAndClearedByAGoodLogin() {
        AuthService auth = newAuthService();
        assertThrows(AuthenticationException.class, () -> auth.login("ada", "wrong"));
        assertThrows(AuthenticationException.class, () -> auth.login("ada", "wrong"));
        assertEquals(2, users.findByUsername("ada").getFailedAttempts());

        auth.login("ada", "ada-pw");

        assertEquals(0, users.findByUsername("ada").getFailedAttempts());
    }

    @Test
    void aDeactivatedAccountCannotLogInAndCanAfterItIsActivatedAgain() {
        AuthService auth = newAuthService();
        UserService service = newUserService(auth);
        auth.login("ada", "ada-pw");
        User dina = service.createUser(new User("dina", "x", "Dina", Role.DISPATCHER), "dina-pw");
        service.deactivate(dina.getUserId());

        AuthService other = newAuthService();
        assertThrows(AuthenticationException.class, () -> other.login("dina", "dina-pw"));
        service.activate(dina.getUserId());

        assertEquals("dina", other.login("dina", "dina-pw").getUsername());
    }

    @Test
    void theLastActiveAdministratorStaysEvenWithTheRealRepository() {
        AuthService auth = newAuthService();
        UserService service = newUserService(auth);
        auth.login("ada", "ada-pw");
        User ben = service.createUser(new User("ben", "x", "Ben Admin", Role.ADMINISTRATOR), "ben-pw");

        service.deactivate(ben.getUserId());

        assertThrows(ValidationException.class, () -> service.deactivate(users.findByUsername("ada").getUserId()));
        assertTrue(users.findByUsername("ada").isActive());
    }

    @Test
    void twoAdministratorsEditingTheSameAccountAtOnceGetAConflictForTheSecondSave() {
        AuthService auth = newAuthService();
        UserService service = newUserService(auth);
        auth.login("ada", "ada-pw");
        User dina = service.createUser(new User("dina", "x", "Dina", Role.DISPATCHER), "dina-pw");
        User staleCopy = users.findById(dina.getUserId()).orElseThrow();

        service.updateUser(dina.getUserId(), "dina", "Dina Renamed");
        staleCopy.setFullName("Dina Other");

        assertThrows(ConcurrentUpdateException.class, () -> users.save(staleCopy));
        assertEquals("Dina Renamed", users.findById(dina.getUserId()).orElseThrow().getFullName());
    }

    @Test
    void anOperatorFromTheRealDatabaseIsRefusedTheUserList() {
        AuthService auth = newAuthService();
        UserService service = newUserService(auth);
        auth.login("ada", "ada-pw");
        service.createUser(new User("omar", "x", "Omar", Role.VESSEL_OPERATOR), "omar-pw");
        auth.logout();
        auth.login("omar", "omar-pw");

        assertThrows(com.fleetops.exception.AccessDeniedException.class, service::listUsers);
    }

    @Test
    void theStoredBlockEndsExactlyFiveMinutesLaterAlsoAfterARestart() {
        AuthService before = newAuthService();
        for (int i = 0; i < AuthService.MAX_FAILED_ATTEMPTS; i++) {
            assertThrows(AuthenticationException.class, () -> before.login("ada", "wrong"));
        }
        assertEquals(clock.localNow().plus(AuthService.LOCK_DURATION), users.findByUsername("ada").getLockedUntil());

        clock.advance(AuthService.LOCK_DURATION.minusSeconds(1));
        assertThrows(AuthenticationException.class, () -> newAuthService().login("ada", "ada-pw"));
        clock.advance(java.time.Duration.ofSeconds(1));
        AuthService afterRestart = newAuthService();

        assertEquals("ada", afterRestart.login("ada", "ada-pw").getUsername());
        assertEquals(0, users.findByUsername("ada").getFailedAttempts());
    }
}
