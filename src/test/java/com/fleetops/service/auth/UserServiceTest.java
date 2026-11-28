package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.admin.AuditService;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UserServiceTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private FakeUserRepository users;
    private AuthService auth;
    private UserService service;
    private AuditService audit;
    private UnitOfWork work;
    private User ada;
    private User dina;
    private User omar;

    @BeforeEach
    void setUp() {
        users = new FakeUserRepository();
        auth = new AuthService(users, hasher);
        audit = mock(AuditService.class);
        work = mock(UnitOfWork.class);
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

    // ----- permissions (NFR-11) -----

    private void assertEveryActionIsRefused(Class<? extends RuntimeException> expected) {
        assertThrows(expected, () -> service.createUser(draft("x", "X", Role.DISPATCHER), "pw"));
        assertThrows(expected, () -> service.updateUser(dina.getUserId(), "dina2", "Dina Two"));
        assertThrows(expected, () -> service.changeRole(dina.getUserId(), Role.ADMINISTRATOR));
        assertThrows(expected, () -> service.deactivate(dina.getUserId()));
        assertThrows(expected, () -> service.activate(dina.getUserId()));
        assertThrows(expected, () -> service.listUsers());
        String hashBefore = users.stored(dina.getUserId()).getPasswordHash();
        assertThrows(expected, () -> service.setPassword(dina.getUserId(), "new-pw", "new-pw"));
        assertEquals(hashBefore, users.stored(dina.getUserId()).getPasswordHash(), "the password is unchanged");
        assertEquals(3, users.findAll().size(), "nothing was created");
        assertEquals(Role.DISPATCHER, users.stored(dina.getUserId()).getRole());
        assertTrue(users.stored(dina.getUserId()).isActive());
        assertEquals("dina", users.stored(dina.getUserId()).getUsername());
    }

    @Test
    void aDispatcherCannotManageAccounts() {
        auth.login("dina", "dina-pw");

        assertEveryActionIsRefused(AccessDeniedException.class);
    }

    @Test
    void aVesselOperatorCannotManageAccounts() {
        auth.login("omar", "omar-pw");

        assertEveryActionIsRefused(AccessDeniedException.class);
    }

    @Test
    void nobodyLoggedInCannotManageAccountsAndGetsALoginRequest() {
        auth.logout();

        assertEveryActionIsRefused(AuthenticationException.class);
    }

    // ----- createUser (FR-03, NFR-09, NFR-10) -----

    @Test
    void createUserSavesAnActiveAccountWithExactlyOneRoleAndAHashedPassword() {
        User created = service.createUser(draft("  newdispatcher ", " New Dispatcher ", Role.DISPATCHER), "Pa55word");

        assertNotEquals(0, created.getUserId());
        User stored = users.stored(created.getUserId());
        assertEquals("newdispatcher", stored.getUsername());
        assertEquals("New Dispatcher", stored.getFullName());
        assertEquals(Role.DISPATCHER, stored.getRole());
        assertTrue(stored.isActive());
        assertNotNull(stored.getCreatedAt());
        assertNotEquals("Pa55word", stored.getPasswordHash());
        assertFalse(stored.getPasswordHash().contains("Pa55word"));
        assertTrue(hasher.verify("Pa55word", stored.getPasswordHash()));
    }

    @Test
    void theNewUserCanLogInWithTheInitialPassword() {
        service.createUser(draft("newop", "New Operator", Role.VESSEL_OPERATOR), "op-secret");
        auth.logout();

        User loggedIn = auth.login("newop", "op-secret");

        assertEquals(Role.VESSEL_OPERATOR, loggedIn.getRole());
    }

    @Test
    void createUserIgnoresIdVersionAndActiveFlagOfTheDraft() {
        User draft = draft("sneaky", "Sneaky", Role.DISPATCHER);
        draft.setUserId(ada.getUserId());
        draft.setVersion(99);
        draft.setActive(false);

        User created = service.createUser(draft, "pw");

        assertNotEquals(ada.getUserId(), created.getUserId());
        assertTrue(users.stored(created.getUserId()).isActive());
        assertEquals("ada", users.stored(ada.getUserId()).getUsername());
    }

    @Test
    void createUserRejectsMissingFieldsAndNamesTheField() {
        assertField("username", () -> service.createUser(draft(null, "X", Role.DISPATCHER), "pw"));
        assertField("username", () -> service.createUser(draft("   ", "X", Role.DISPATCHER), "pw"));
        assertField("fullName", () -> service.createUser(draft("x", null, Role.DISPATCHER), "pw"));
        assertField("fullName", () -> service.createUser(draft("x", " ", Role.DISPATCHER), "pw"));
        assertField("role", () -> service.createUser(draft("x", "X", null), "pw"));
        assertField("password", () -> service.createUser(draft("x", "X", Role.DISPATCHER), null));
        assertField("password", () -> service.createUser(draft("x", "X", Role.DISPATCHER), "   "));
        assertEquals(3, users.findAll().size());
    }

    @Test
    void createUserRejectsTooLongNames() {
        assertField("username", () -> service.createUser(draft("u".repeat(51), "X", Role.DISPATCHER), "pw"));
        assertField("fullName", () -> service.createUser(draft("x", "F".repeat(101), Role.DISPATCHER), "pw"));

        service.createUser(draft("u".repeat(50), "F".repeat(100), Role.DISPATCHER), "pw");
        assertEquals(4, users.findAll().size());
    }

    @Test
    void createUserRejectsATakenUserNameEvenInOtherLetterCase() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> service.createUser(draft("DINA", "Another Dina", Role.DISPATCHER), "pw"));

        assertEquals("username", e.getField());
        assertTrue(e.getMessage().contains("already taken"));
        assertEquals(3, users.findAll().size());
    }

    @Test
    void createUserRequiresADraft() {
        assertThrows(NullPointerException.class, () -> service.createUser(null, "pw"));
    }

    // ----- updateUser (FR-04) -----

    @Test
    void updateUserChangesUserNameAndFullName() {
        User updated = service.updateUser(dina.getUserId(), " dina.d ", " Dina D. ");

        assertEquals("dina.d", updated.getUsername());
        assertEquals("Dina D.", updated.getFullName());
        assertEquals("dina.d", users.stored(dina.getUserId()).getUsername());
        assertEquals(Role.DISPATCHER, users.stored(dina.getUserId()).getRole());
    }

    @Test
    void updateUserMayKeepTheOwnUserName() {
        User updated = service.updateUser(dina.getUserId(), "dina", "Dina Renamed");

        assertEquals("Dina Renamed", updated.getFullName());
    }

    @Test
    void updateUserRejectsAUserNameOfAnotherAccountAndBadInput() {
        assertField("username", () -> service.updateUser(dina.getUserId(), "omar", "Dina"));
        assertField("username", () -> service.updateUser(dina.getUserId(), " ", "Dina"));
        assertField("fullName", () -> service.updateUser(dina.getUserId(), "dina", ""));
        assertField("userId", () -> service.updateUser(999, "ghost", "Ghost"));
        assertEquals("dina", users.stored(dina.getUserId()).getUsername());
    }

    // ----- changeRole (FR-03, FR-84) -----

    @Test
    void changeRoleGivesTheAccountExactlyTheNewRole() {
        service.changeRole(omar.getUserId(), Role.DISPATCHER);

        assertEquals(Role.DISPATCHER, users.stored(omar.getUserId()).getRole());
    }

    @Test
    void changeRoleToTheSameRoleChangesNothing() {
        int version = users.stored(omar.getUserId()).getVersion();

        service.changeRole(omar.getUserId(), Role.VESSEL_OPERATOR);

        assertEquals(version, users.stored(omar.getUserId()).getVersion());
    }

    @Test
    void anAdministratorCannotChangeTheirOwnRole() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> service.changeRole(ada.getUserId(), Role.DISPATCHER));

        assertEquals("role", e.getField());
        assertEquals(Role.ADMINISTRATOR, users.stored(ada.getUserId()).getRole());
    }

    @Test
    void anotherAdministratorMayBeDemotedWhileOneStaysActive() {
        User second = service.createUser(draft("ben", "Ben Admin", Role.ADMINISTRATOR), "pw");

        service.changeRole(second.getUserId(), Role.DISPATCHER);

        assertEquals(Role.DISPATCHER, users.stored(second.getUserId()).getRole());
    }

    @Test
    void changeRoleRejectsAnUnknownAccountAndAMissingRole() {
        assertField("userId", () -> service.changeRole(999, Role.DISPATCHER));
        assertField("role", () -> service.changeRole(omar.getUserId(), null));
    }

    // ----- deactivate / activate (FR-04, FR-84) -----

    @Test
    void deactivateStopsTheAccountFromLoggingIn() {
        service.deactivate(dina.getUserId());

        assertFalse(users.stored(dina.getUserId()).isActive());
        auth.logout();
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));
        assertTrue(e.getMessage().contains("deactivated"));
    }

    @Test
    void activateLetsTheAccountLogInAgain() {
        service.deactivate(dina.getUserId());

        service.activate(dina.getUserId());

        assertTrue(users.stored(dina.getUserId()).isActive());
        auth.logout();
        assertEquals("dina", auth.login("dina", "dina-pw").getUsername());
    }

    @Test
    void deactivatingOrActivatingTwiceChangesNothing() {
        service.deactivate(dina.getUserId());
        int version = users.stored(dina.getUserId()).getVersion();
        service.deactivate(dina.getUserId());
        assertEquals(version, users.stored(dina.getUserId()).getVersion());

        service.activate(dina.getUserId());
        version = users.stored(dina.getUserId()).getVersion();
        service.activate(dina.getUserId());
        assertEquals(version, users.stored(dina.getUserId()).getVersion());
    }

    @Test
    void anAdministratorCannotDeactivateTheirOwnAccount() {
        ValidationException e = assertThrows(ValidationException.class, () -> service.deactivate(ada.getUserId()));

        assertEquals("active", e.getField());
        assertTrue(users.stored(ada.getUserId()).isActive());
    }

    @Test
    void anotherAdministratorMayBeDeactivatedWhileOneStaysActive() {
        User ben = service.createUser(draft("ben", "Ben Admin", Role.ADMINISTRATOR), "pw");

        service.deactivate(ben.getUserId());

        assertFalse(users.stored(ben.getUserId()).isActive());
        assertTrue(users.stored(ada.getUserId()).isActive());
    }

    @Test
    void theLastActiveAdministratorIsNeverDeactivatedOrDemoted() {
        // Ada is logged in, but her stored account is already inactive (for example another
        // administrator deactivated her a moment ago). Ben is then the only active administrator.
        User ben = service.createUser(draft("ben", "Ben Admin", Role.ADMINISTRATOR), "pw");
        User storedAda = users.stored(ada.getUserId());
        storedAda.setActive(false);
        users.save(storedAda);

        ValidationException deactivate = assertThrows(ValidationException.class,
                () -> service.deactivate(ben.getUserId()));
        ValidationException demote = assertThrows(ValidationException.class,
                () -> service.changeRole(ben.getUserId(), Role.DISPATCHER));

        assertTrue(deactivate.getMessage().contains("At least one active Administrator"));
        assertTrue(demote.getMessage().contains("At least one active Administrator"));
        assertTrue(users.stored(ben.getUserId()).isActive());
        assertEquals(Role.ADMINISTRATOR, users.stored(ben.getUserId()).getRole());
    }

    @Test
    void deactivateAndActivateRejectAnUnknownAccount() {
        assertField("userId", () -> service.deactivate(999));
        assertField("userId", () -> service.activate(999));
    }

    // ----- listUsers -----

    @Test
    void listUsersReturnsAllAccountsOrderedByUserName() {
        users.add(new User("Zed", hasher.hash("pw"), "Zed", Role.DISPATCHER));
        users.add(new User("bob", hasher.hash("pw"), "Bob", Role.DISPATCHER));

        List<User> all = service.listUsers();

        assertEquals(List.of("ada", "bob", "dina", "omar", "Zed"), all.stream().map(User::getUsername).toList());
    }

    // ----- concurrent changes (FR-83) -----

    @Test
    void aConflictingSaveIsReportedToTheCaller() {
        service.deactivate(dina.getUserId());
        Consumer<User> conflict = user -> {
            throw new ConcurrentUpdateException("User");
        };
        users.beforeSave = conflict;

        assertThrows(ConcurrentUpdateException.class, () -> service.activate(dina.getUserId()));
        assertThrows(ConcurrentUpdateException.class, () -> service.deactivate(omar.getUserId()));
        assertThrows(ConcurrentUpdateException.class, () -> service.changeRole(omar.getUserId(), Role.DISPATCHER));
        assertThrows(ConcurrentUpdateException.class, () -> service.updateUser(omar.getUserId(), "omar2", "Omar 2"));
        assertThrows(ConcurrentUpdateException.class,
                () -> service.createUser(draft("fresh", "Fresh", Role.DISPATCHER), "pw"));
    }

    @Test
    void constructorArgumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new UserService(null, hasher, auth, audit, work));
        assertThrows(NullPointerException.class, () -> new UserService(users, null, auth, audit, work));
        assertThrows(NullPointerException.class, () -> new UserService(users, hasher, null, audit, work));
        assertThrows(NullPointerException.class, () -> new UserService(users, hasher, auth, null, work));
        assertThrows(NullPointerException.class, () -> new UserService(users, hasher, auth, audit, null));
    }

    private static void assertField(String field, org.junit.jupiter.api.function.Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    // ----- setPassword (FR-04, NFR-10, NFR-11, NFR-13) -----

    @Test
    void anAdministratorSetsAPasswordThatIsStoredOnlyAsASaltedHash() {
        service.setPassword(dina.getUserId(), "Fresh-Pa55", "Fresh-Pa55");

        String hash = users.stored(dina.getUserId()).getPasswordHash();
        assertNotEquals("Fresh-Pa55", hash);
        assertFalse(hash.contains("Fresh-Pa55"));
        assertTrue(hasher.verify("Fresh-Pa55", hash));
        auth.logout();
        assertEquals(dina.getUserId(), auth.login("dina", "Fresh-Pa55").getUserId(), "the owner logs in with it");
        assertThrows(AuthenticationException.class, () -> auth.login("dina", "dina-pw"), "the old password no longer works");
    }

    @Test
    void theAuditEntryRecordsWhoAndForWhomButNeverThePassword() {
        service.setPassword(dina.getUserId(), "Secret-123", "Secret-123");

        org.mockito.ArgumentCaptor<String> oldValue = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<String> newValue = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(audit).record(org.mockito.ArgumentMatchers.eq(ada),
                org.mockito.ArgumentMatchers.eq(com.fleetops.domain.enums.AuditEntityType.USER),
                org.mockito.ArgumentMatchers.eq(dina.getUserId()), org.mockito.ArgumentMatchers.eq(UserService.ACTION_PASSWORD_SET),
                oldValue.capture(), newValue.capture());
        for (String value : new String[] {oldValue.getValue(), newValue.getValue(), UserService.ACTION_PASSWORD_SET}) {
            assertFalse(value != null && value.contains("Secret-123"), "no password in the audit entry");
        }
    }

    @Test
    void theSameRuleAsForANewAccountAppliesAndBothPasswordsMustMatch() {
        String hashBefore = users.stored(dina.getUserId()).getPasswordHash();

        assertEquals("password", assertThrows(ValidationException.class,
                () -> service.setPassword(dina.getUserId(), "  ", "  ")).getField());
        assertEquals("password", assertThrows(ValidationException.class,
                () -> service.setPassword(dina.getUserId(), null, null)).getField());
        assertEquals("confirmation", assertThrows(ValidationException.class,
                () -> service.setPassword(dina.getUserId(), "one-pw", "two-pw")).getField());
        assertEquals("userId", assertThrows(ValidationException.class,
                () -> service.setPassword(999, "one-pw", "one-pw")).getField());
        assertEquals(hashBefore, users.stored(dina.getUserId()).getPasswordHash());
        org.mockito.Mockito.verify(audit, org.mockito.Mockito.never()).record(any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.eq(UserService.ACTION_PASSWORD_SET), any(), any());
    }

    @Test
    void aNewPasswordUnblocksALockedAccount() {
        User stored = users.stored(dina.getUserId());
        stored.setFailedAttempts(5);
        stored.setLockedUntil(java.time.LocalDateTime.now().plusMinutes(5));

        service.setPassword(dina.getUserId(), "Fresh-Pa55", "Fresh-Pa55");

        assertEquals(0, users.stored(dina.getUserId()).getFailedAttempts());
        assertEquals(null, users.stored(dina.getUserId()).getLockedUntil());
        auth.logout();
        assertEquals(dina.getUserId(), auth.login("dina", "Fresh-Pa55").getUserId());
    }
}
