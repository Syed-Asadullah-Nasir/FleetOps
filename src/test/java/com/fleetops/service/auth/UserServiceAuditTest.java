package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The audit entries that {@link UserService} writes for account changes (NFR-13). */
@Tag("unit")
class UserServiceAuditTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private FakeUserRepository users;
    private AuthService auth;
    private AuditService audit;
    private UserService service;
    private User ada;
    private User dina;
    private User omar;

    @BeforeEach
    void setUp() {
        users = new FakeUserRepository();
        auth = new AuthService(users, hasher);
        audit = mock(AuditService.class);
        UnitOfWork work = mock(UnitOfWork.class);
        when(work.inTransaction(any())).thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
        service = new UserService(users, hasher, auth, audit, work);
        ada = users.add(new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR));
        dina = users.add(new User("dina", hasher.hash("dina-pw"), "Dina Dispatcher", Role.DISPATCHER));
        omar = users.add(new User("omar", hasher.hash("omar-pw"), "Omar Operator", Role.VESSEL_OPERATOR));
        auth.login("ada", "ada-pw");
    }

    private static User draft(String username, String fullName, Role role) {
        return new User(username, "ignored", fullName, role);
    }

    @Test
    void createUserRecordsTheNewAccountWithItsRoleAndTheAdministrator() {
        User created = service.createUser(draft("sara", "Sara Sailor", Role.VESSEL_OPERATOR), "sara-pw");

        verify(audit).record(eq(currentAdmin()), eq(AuditEntityType.USER), eq(created.getUserId()), eq("CREATE"),
                eq(null), eq("VESSEL_OPERATOR"));
    }

    @Test
    void createUserNeverWritesThePasswordOrItsHashToTheLog() {
        service.createUser(draft("sara", "Sara Sailor", Role.DISPATCHER), "very-secret-pw");

        ArgumentCaptor<String> texts = ArgumentCaptor.forClass(String.class);
        verify(audit).record(any(), any(), anyInt(), texts.capture(), texts.capture(), texts.capture());
        String stored = users.findByUsername("sara").getPasswordHash();
        texts.getAllValues().forEach(text -> {
            if (text != null) {
                assertEquals(false, text.contains("very-secret-pw") || text.contains(stored));
            }
        });
    }

    @Test
    void updateUserRecordsTheOldAndNewNames() {
        service.updateUser(dina.getUserId(), "dina2", "Dina Two");

        verify(audit).record(eq(currentAdmin()), eq(AuditEntityType.USER), eq(dina.getUserId()), eq("UPDATE"),
                eq("dina (Dina Dispatcher)"), eq("dina2 (Dina Two)"));
    }

    @Test
    void updateUserWithTheSameNamesRecordsNothing() {
        service.updateUser(dina.getUserId(), "dina", "Dina Dispatcher");

        verifyNoInteractions(audit);
    }

    @Test
    void changeRoleRecordsTheOldAndNewRole() {
        service.changeRole(dina.getUserId(), Role.ADMINISTRATOR);

        verify(audit).record(eq(currentAdmin()), eq(AuditEntityType.USER), eq(dina.getUserId()), eq("ROLE_CHANGE"),
                eq("DISPATCHER"), eq("ADMINISTRATOR"));
    }

    @Test
    void changeRoleToTheSameRoleRecordsNothing() {
        service.changeRole(dina.getUserId(), Role.DISPATCHER);

        verifyNoInteractions(audit);
    }

    @Test
    void deactivateRecordsTheChangeFromActiveToInactive() {
        service.deactivate(omar.getUserId());

        verify(audit).record(eq(currentAdmin()), eq(AuditEntityType.USER), eq(omar.getUserId()), eq("DEACTIVATE"),
                eq("ACTIVE"), eq("INACTIVE"));
    }

    @Test
    void activateRecordsTheChangeFromInactiveToActive() {
        service.deactivate(omar.getUserId());

        service.activate(omar.getUserId());

        verify(audit).record(eq(currentAdmin()), eq(AuditEntityType.USER), eq(omar.getUserId()), eq("ACTIVATE"),
                eq("INACTIVE"), eq("ACTIVE"));
    }

    @Test
    void deactivatingOrActivatingTwiceRecordsOnlyTheRealChange() {
        service.activate(omar.getUserId());
        service.deactivate(omar.getUserId());
        service.deactivate(omar.getUserId());

        verify(audit, never()).record(any(), any(), anyInt(), eq("ACTIVATE"), anyString(), anyString());
        verify(audit).record(any(), any(), eq(omar.getUserId()), eq("DEACTIVATE"), anyString(), anyString());
    }

    @Test
    void refusedChangesRecordNothing() {
        assertThrows(ValidationException.class, () -> service.changeRole(ada.getUserId(), Role.DISPATCHER));
        assertThrows(ValidationException.class, () -> service.deactivate(ada.getUserId()));
        assertThrows(ValidationException.class, () -> service.createUser(draft("dina", "Again", Role.DISPATCHER), "pw"));
        assertThrows(ValidationException.class, () -> service.updateUser(999, "x", "X"));

        verifyNoInteractions(audit);
    }

    @Test
    void aDispatcherIsRefusedAndNothingIsRecorded() {
        auth.login("dina", "dina-pw");

        assertThrows(AccessDeniedException.class, () -> service.deactivate(omar.getUserId()));
        assertThrows(AccessDeniedException.class, () -> service.changeRole(omar.getUserId(), Role.ADMINISTRATOR));

        verifyNoInteractions(audit);
    }

    @Test
    void aConflictingSaveRecordsNothing() {
        users.beforeSave = user -> {
            if (user.getUserId() == dina.getUserId()) {
                throw new ConcurrentUpdateException("User");
            }
        };

        assertThrows(ConcurrentUpdateException.class, () -> service.changeRole(dina.getUserId(), Role.ADMINISTRATOR));
        assertThrows(ConcurrentUpdateException.class, () -> service.deactivate(dina.getUserId()));

        verifyNoInteractions(audit);
    }

    private User currentAdmin() {
        return auth.currentUser();
    }
}
