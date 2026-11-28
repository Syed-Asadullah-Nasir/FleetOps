package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
class AdminBootstrapTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private FakeUserRepository users;
    private AuditService audit;
    private AdminBootstrap bootstrap;

    @BeforeEach
    void setUp() {
        users = new FakeUserRepository();
        audit = mock(AuditService.class);
        UnitOfWork work = mock(UnitOfWork.class);
        when(work.inTransaction(any())).thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
        bootstrap = new AdminBootstrap(users, hasher, audit, work);
    }

    @Test
    void emptyTableNeedsAnAdministrator() {
        assertTrue(bootstrap.isNeeded());
    }

    @Test
    void emptyTableCreatesExactlyOneActiveAdministratorWithAHashedPassword() {
        Optional<User> created = bootstrap.createFirstAdministrator(" boss ", "choose-me-1", "choose-me-1");

        assertTrue(created.isPresent());
        assertEquals(1, users.findAll().size());
        User stored = users.findByUsername("boss");
        assertEquals(Role.ADMINISTRATOR, stored.getRole());
        assertTrue(stored.isActive());
        assertEquals(AdminBootstrap.FULL_NAME, stored.getFullName());
        assertNotEquals("choose-me-1", stored.getPasswordHash());
        assertTrue(hasher.verify("choose-me-1", stored.getPasswordHash()));
        assertFalse(bootstrap.isNeeded());
    }

    @Test
    void theNewAdministratorCanLogIn() {
        bootstrap.createFirstAdministrator("boss", "choose-me-1", "choose-me-1");

        assertEquals("boss", new AuthService(users, hasher).login("boss", "choose-me-1").getUsername());
    }

    @Test
    void creationIsAuditedWithTheNewAdministratorAndNeverWithThePassword() {
        User created = bootstrap.createFirstAdministrator("boss", "choose-me-1", "choose-me-1").orElseThrow();

        ArgumentCaptor<String> texts = ArgumentCaptor.forClass(String.class);
        verify(audit).record(eq(created), eq(AuditEntityType.USER), eq(created.getUserId()), texts.capture(),
                eq(null), texts.capture());
        assertEquals("CREATE", texts.getAllValues().get(0));
        assertEquals("ADMINISTRATOR", texts.getAllValues().get(1));
        texts.getAllValues().forEach(text -> assertFalse(text.contains("choose-me-1")));
    }

    @Test
    void nonEmptyTableDoesNothing() {
        users.add(new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR));

        assertFalse(bootstrap.isNeeded());
        assertTrue(bootstrap.createFirstAdministrator("boss", "choose-me-1", "choose-me-1").isEmpty());
        assertEquals(1, users.findAll().size());
        assertEquals(null, users.findByUsername("boss"));
        verifyNoInteractions(audit);
    }

    @Test
    void blankPasswordIsRejectedWithTheSameMessageAsUserService() {
        for (String weak : new String[] {null, "", "    "}) {
            ValidationException e = assertThrows(ValidationException.class,
                    () -> bootstrap.createFirstAdministrator("boss", weak, weak));
            assertEquals("password", e.getField());
            assertEquals("Please enter a password.", e.getMessage());
        }
        assertTrue(users.findAll().isEmpty());
    }

    @Test
    void mismatchedPasswordsAreRejected() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> bootstrap.createFirstAdministrator("boss", "choose-me-1", "choose-me-2"));

        assertEquals("confirmation", e.getField());
        assertEquals("The two passwords are not the same.", e.getMessage());
        assertTrue(users.findAll().isEmpty());
        verifyNoInteractions(audit);
    }

    @Test
    void missingConfirmationCountsAsMismatch() {
        assertThrows(ValidationException.class, () -> bootstrap.createFirstAdministrator("boss", "choose-me-1", null));
        assertTrue(users.findAll().isEmpty());
    }

    @Test
    void userNameIsRequiredAndLimited() {
        ValidationException missing = assertThrows(ValidationException.class,
                () -> bootstrap.createFirstAdministrator("  ", "pw", "pw"));
        assertEquals("username", missing.getField());
        String tooLong = "x".repeat(UserService.MAX_USERNAME_LENGTH + 1);
        assertThrows(ValidationException.class, () -> bootstrap.createFirstAdministrator(tooLong, "pw", "pw"));
        assertTrue(users.findAll().isEmpty());
    }

    @Test
    void aFailingTransactionCreatesNoAccountAndNoAuditEntry() {
        UnitOfWork work = mock(UnitOfWork.class);
        when(work.inTransaction(any())).thenThrow(new IllegalStateException("database down"));
        AdminBootstrap failing = new AdminBootstrap(users, hasher, audit, work);

        assertThrows(IllegalStateException.class, () -> failing.createFirstAdministrator("boss", "pw", "pw"));
        assertTrue(users.findAll().isEmpty());
        verify(audit, org.mockito.Mockito.never()).record(any(), any(), anyInt(), any(), any(), any());
    }
}
