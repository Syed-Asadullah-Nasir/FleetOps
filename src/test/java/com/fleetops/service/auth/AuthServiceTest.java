package com.fleetops.service.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.security.PasswordHasher;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private FakeUserRepository users;
    private AuthService auth;
    private User dina;
    private User omar;

    @BeforeEach
    void setUp() {
        users = new FakeUserRepository();
        auth = new AuthService(users, hasher);
        dina = users.add(new User("dina", hasher.hash("dina-pw"), "Dina Dispatcher", Role.DISPATCHER));
        omar = users.add(new User("omar", hasher.hash("omar-pw"), "Omar Operator", Role.VESSEL_OPERATOR));
    }

    private void failTimes(String username, int times) {
        for (int i = 0; i < times; i++) {
            assertThrows(AuthenticationException.class, () -> auth.login(username, "wrong"));
        }
    }

    @Test
    void aValidLoginReturnsTheUserAndRemembersIt() {
        User user = auth.login("dina", "dina-pw");

        assertEquals("dina", user.getUsername());
        assertEquals(Role.DISPATCHER, user.getRole());
        assertSame(user, auth.currentUser());
    }

    @Test
    void surroundingSpacesInTheUserNameAreIgnored() {
        assertEquals("dina", auth.login("  dina  ", "dina-pw").getUsername());
    }

    @Test
    void nobodyIsLoggedInAtFirstAndLogoutForgetsTheUser() {
        assertNull(auth.currentUser());

        auth.login("dina", "dina-pw");
        assertNotNull(auth.currentUser());
        auth.logout();

        assertNull(auth.currentUser());
        auth.logout();
        assertNull(auth.currentUser());
    }

    @Test
    void aSecondLoginReplacesTheFirstUser() {
        auth.login("dina", "dina-pw");

        auth.login("omar", "omar-pw");

        assertEquals("omar", auth.currentUser().getUsername());
    }

    @Test
    void aWrongPasswordIsRefusedAndCounted() {
        AuthenticationException e = assertThrows(AuthenticationException.class, () -> auth.login("dina", "nope"));

        assertEquals(AuthService.INVALID_CREDENTIALS, e.getMessage());
        assertNull(auth.currentUser());
        assertEquals(1, users.stored(dina.getUserId()).getFailedAttempts());
    }

    @Test
    void anUnknownUserGetsTheSameMessageAsAWrongPassword() {
        int savesBefore = users.saveCount;
        AuthenticationException unknown = assertThrows(AuthenticationException.class,
                () -> auth.login("nobody", "whatever"));
        assertEquals(savesBefore, users.saveCount, "an unknown user changes nothing in the database");

        AuthenticationException wrong = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "whatever"));

        assertEquals(wrong.getMessage(), unknown.getMessage());
    }

    @Test
    void emptyFieldsAreRejectedBeforeAnythingIsLookedUp() {
        ValidationException noName = assertThrows(ValidationException.class, () -> auth.login("  ", "pw"));
        ValidationException nullName = assertThrows(ValidationException.class, () -> auth.login(null, "pw"));
        ValidationException noPassword = assertThrows(ValidationException.class, () -> auth.login("dina", ""));
        ValidationException nullPassword = assertThrows(ValidationException.class, () -> auth.login("dina", null));

        assertEquals("username", noName.getField());
        assertEquals("username", nullName.getField());
        assertEquals("password", noPassword.getField());
        assertEquals("password", nullPassword.getField());
        assertEquals(0, users.stored(dina.getUserId()).getFailedAttempts());
    }

    @Test
    void theFifthWrongPasswordBlocksTheAccountForFiveMinutes() {
        failTimes("dina", 4);
        assertEquals(4, users.stored(dina.getUserId()).getFailedAttempts());
        assertNull(users.stored(dina.getUserId()).getLockedUntil());

        LocalDateTime before = LocalDateTime.now();
        AuthenticationException fifth = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "wrong"));
        LocalDateTime after = LocalDateTime.now();

        assertTrue(fifth.getMessage().contains("blocked"), fifth.getMessage());
        assertTrue(fifth.getMessage().contains("5 minutes"), fifth.getMessage());
        User stored = users.stored(dina.getUserId());
        assertFalse(stored.getLockedUntil().isBefore(before.plus(AuthService.LOCK_DURATION)));
        assertFalse(stored.getLockedUntil().isAfter(after.plus(AuthService.LOCK_DURATION)));
        assertEquals(0, stored.getFailedAttempts(), "the count starts again for the next block");
        assertEquals(5, AuthService.MAX_FAILED_ATTEMPTS);
        assertEquals(Duration.ofMinutes(5), AuthService.LOCK_DURATION);
    }

    @Test
    void fourWrongPasswordsDoNotBlockAndTheNextGoodLoginClearsTheCount() {
        failTimes("dina", 4);

        User user = auth.login("dina", "dina-pw");

        assertEquals(0, user.getFailedAttempts());
        assertEquals(0, users.stored(dina.getUserId()).getFailedAttempts());
        assertNull(users.stored(dina.getUserId()).getLockedUntil());
    }

    @Test
    void aBlockedAccountIsRefusedEvenWithTheRightPasswordAndTheBlockIsNotExtended() {
        failTimes("dina", 5);
        LocalDateTime lockedUntil = users.stored(dina.getUserId()).getLockedUntil();

        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));
        failTimes("dina", 1);

        assertTrue(e.getMessage().contains("blocked"), e.getMessage());
        assertNull(auth.currentUser());
        User stored = users.stored(dina.getUserId());
        assertEquals(lockedUntil, stored.getLockedUntil());
        assertEquals(0, stored.getFailedAttempts(), "attempts while blocked are not counted");
    }

    @Test
    void theBlockEndsAfterFiveMinutes() {
        failTimes("dina", 5);
        User stored = users.stored(dina.getUserId());
        stored.setLockedUntil(LocalDateTime.now().minusSeconds(1));
        users.save(stored);

        User user = auth.login("dina", "dina-pw");

        assertEquals("dina", user.getUsername());
        assertNull(users.stored(dina.getUserId()).getLockedUntil());
    }

    @Test
    void afterTheBlockEndsTheUserGetsAFreshSetOfFiveTries() {
        failTimes("dina", 5);
        User stored = users.stored(dina.getUserId());
        stored.setLockedUntil(LocalDateTime.now().minusSeconds(1));
        users.save(stored);

        failTimes("dina", 4);
        assertEquals(4, users.stored(dina.getUserId()).getFailedAttempts());
        assertNull(users.stored(dina.getUserId()).getLockedUntil(), "the old block is cleared");
        failTimes("dina", 1);

        assertTrue(users.stored(dina.getUserId()).isLocked());
    }

    @Test
    void theBlockOnlyAppliesToTheAccountThatFailed() {
        failTimes("dina", 5);

        assertEquals("omar", auth.login("omar", "omar-pw").getUsername());
        assertEquals(0, users.stored(omar.getUserId()).getFailedAttempts());
    }

    @Test
    void theBlockMessageRoundsUpAndUsesTheSingularForOneMinute() {
        User stored = users.stored(dina.getUserId());
        stored.setLockedUntil(LocalDateTime.now().plusSeconds(90));
        users.save(stored);
        AuthenticationException ninety = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));

        stored = users.stored(dina.getUserId());
        stored.setLockedUntil(LocalDateTime.now().plusSeconds(20));
        users.save(stored);
        AuthenticationException twenty = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));

        assertTrue(ninety.getMessage().endsWith("in 2 minutes."), ninety.getMessage());
        assertTrue(twenty.getMessage().endsWith("in 1 minute."), twenty.getMessage());
    }

    @Test
    void aDeactivatedAccountCannotLogInOnceTheRightPasswordWasGiven() {
        User stored = users.stored(omar.getUserId());
        stored.setActive(false);
        users.save(stored);

        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login("omar", "omar-pw"));

        assertTrue(e.getMessage().contains("deactivated"), e.getMessage());
        assertNull(auth.currentUser());
    }

    @Test
    void aDeactivatedAccountWithAWrongPasswordLooksLikeAnyOtherWrongPassword() {
        User stored = users.stored(omar.getUserId());
        stored.setActive(false);
        users.save(stored);

        AuthenticationException e = assertThrows(AuthenticationException.class, () -> auth.login("omar", "wrong"));

        assertEquals(AuthService.INVALID_CREDENTIALS, e.getMessage());
    }

    @Test
    void aCountingConflictDoesNotChangeTheOutcomeOfAFailedLogin() {
        users.beforeSave = user -> {
            throw new ConcurrentUpdateException("User");
        };

        AuthenticationException e = assertThrows(AuthenticationException.class, () -> auth.login("dina", "wrong"));

        assertEquals(AuthService.INVALID_CREDENTIALS, e.getMessage());
    }

    @Test
    void aConflictWhileClearingTheCountStillLogsInWithTheStoredAccount() {
        failTimes("dina", 2);
        users.beforeSave = user -> {
            throw new ConcurrentUpdateException("User");
        };

        User user = auth.login("dina", "dina-pw");

        assertEquals("dina", user.getUsername());
        assertSame(user, auth.currentUser());
    }

    @Test
    void aSuccessfulLoginWithoutAnythingToClearDoesNotWriteToTheDatabase() {
        int saves = users.saveCount;

        auth.login("dina", "dina-pw");

        assertEquals(saves, users.saveCount);
    }

    @Test
    void constructorArgumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new AuthService(null, hasher));
        assertThrows(NullPointerException.class, () -> new AuthService(users, null));
    }
}
