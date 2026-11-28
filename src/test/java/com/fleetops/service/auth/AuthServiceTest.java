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
import com.fleetops.testsupport.MutableClock;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AuthServiceTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private FakeUserRepository users;
    private AuthService auth;
    /** The service's clock: the tests move it, no real time passes (NFR-27 boundary). */
    private MutableClock clock;
    private User dina;
    private User omar;

    @BeforeEach
    void setUp() {
        users = new FakeUserRepository();
        clock = new MutableClock(LocalDateTime.of(2026, 3, 2, 9, 0));
        auth = new AuthService(users, hasher, clock);
        dina = users.add(new User("dina", hasher.hash("dina-pw"), "Dina Dispatcher", Role.DISPATCHER));
        omar = users.add(new User("omar", hasher.hash("omar-pw"), "Omar Operator", Role.VESSEL_OPERATOR));
    }

    private void failTimes(String username, int times) {
        for (int i = 0; i < times; i++) {
            assertThrows(AuthenticationException.class, () -> auth.login(username, "wrong"));
        }
    }

    @Test
    void sessionListenersAreToldAboutLoginAndLogoutAndAFailingOneStopsNothing() {
        java.util.List<String> told = new java.util.ArrayList<>();
        auth.addSessionListener(new AuthService.SessionListener() {
            @Override
            public void loggedIn(User user) {
                throw new IllegalStateException("a listener that fails");
            }

            @Override
            public void loggingOut(User user) {
                throw new IllegalStateException("a listener that fails");
            }
        });
        auth.addSessionListener(new AuthService.SessionListener() {
            @Override
            public void loggedIn(User user) {
                told.add("in " + user.getUsername() + " current=" + auth.currentUser().getUsername());
            }

            @Override
            public void loggingOut(User user) {
                told.add("out " + user.getUsername() + " current=" + auth.currentUser().getUsername());
            }
        });

        auth.login("dina", "dina-pw");
        auth.logout();
        auth.logout();

        assertEquals(java.util.List.of("in dina current=dina", "out dina current=dina"), told,
                "told once each, and at logout the user is still the current user");
        assertNull(auth.currentUser());
    }

    @Test
    void aRefusedLoginTellsNoListener() {
        java.util.List<String> told = new java.util.ArrayList<>();
        auth.addSessionListener(new AuthService.SessionListener() {
            @Override
            public void loggedIn(User user) {
                told.add("in");
            }

            @Override
            public void loggingOut(User user) {
                told.add("out");
            }
        });

        assertThrows(AuthenticationException.class, () -> auth.login("dina", "wrong"));

        assertTrue(told.isEmpty());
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

        AuthenticationException fifth = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "wrong"));

        assertTrue(fifth.getMessage().contains("blocked"), fifth.getMessage());
        assertTrue(fifth.getMessage().contains("5 minutes"), fifth.getMessage());
        User stored = users.stored(dina.getUserId());
        assertEquals(clock.localNow().plus(AuthService.LOCK_DURATION), stored.getLockedUntil());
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
        stored.setLockedUntil(clock.localNow().minusSeconds(1));
        users.save(stored);

        User user = auth.login("dina", "dina-pw");

        assertEquals("dina", user.getUsername());
        assertNull(users.stored(dina.getUserId()).getLockedUntil());
    }

    @Test
    void afterTheBlockEndsTheUserGetsAFreshSetOfFiveTries() {
        failTimes("dina", 5);
        User stored = users.stored(dina.getUserId());
        stored.setLockedUntil(clock.localNow().minusSeconds(1));
        users.save(stored);

        failTimes("dina", 4);
        assertEquals(4, users.stored(dina.getUserId()).getFailedAttempts());
        assertNull(users.stored(dina.getUserId()).getLockedUntil(), "the old block is cleared");
        failTimes("dina", 1);

        assertTrue(users.stored(dina.getUserId()).isLocked(clock.localNow()));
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
        stored.setLockedUntil(clock.localNow().plusSeconds(90));
        users.save(stored);
        AuthenticationException ninety = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));

        stored = users.stored(dina.getUserId());
        stored.setLockedUntil(clock.localNow().plusSeconds(20));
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
    void oneNanosecondBeforeTheFiveMinutesAreOverTheRightPasswordIsStillRefused() {
        failTimes("dina", 5);

        clock.advance(AuthService.LOCK_DURATION.minusNanos(1));
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> auth.login("dina", "dina-pw"));

        assertTrue(e.getMessage().endsWith("in 1 minute."), e.getMessage());
        assertNull(auth.currentUser());
        assertTrue(users.stored(dina.getUserId()).isLocked(clock.localNow()));
    }

    @Test
    void exactlyFiveMinutesAfterTheFifthWrongPasswordTheRightPasswordLogsIn() {
        failTimes("dina", 4);
        clock.advance(Duration.ofMinutes(2));
        failTimes("dina", 1);

        clock.advance(AuthService.LOCK_DURATION);
        User user = auth.login("dina", "dina-pw");

        assertEquals("dina", user.getUsername());
        assertNull(users.stored(dina.getUserId()).getLockedUntil(), "the block is cleared after a good login");
    }

    @Test
    void theBlockStartsAtTheFifthWrongPasswordNotAtTheFirst() {
        failTimes("dina", 1);
        clock.advance(Duration.ofMinutes(4));
        failTimes("dina", 4);

        clock.advance(Duration.ofMinutes(4));

        assertThrows(AuthenticationException.class, () -> auth.login("dina", "dina-pw"),
                "four minutes after the fifth try the account is still blocked");
    }

    @Test
    void aWrongPasswordRightAfterTheBlockEndsCountsAsTheFirstOfANewSet() {
        failTimes("dina", 5);
        clock.advance(AuthService.LOCK_DURATION);

        AuthenticationException e = assertThrows(AuthenticationException.class, () -> auth.login("dina", "wrong"));

        assertEquals(AuthService.INVALID_CREDENTIALS, e.getMessage());
        assertEquals(1, users.stored(dina.getUserId()).getFailedAttempts());
        assertNull(users.stored(dina.getUserId()).getLockedUntil());
    }

    @Test
    void constructorArgumentsAreRequired() {
        assertThrows(NullPointerException.class, () -> new AuthService(null, hasher));
        assertThrows(NullPointerException.class, () -> new AuthService(users, null));
        assertThrows(NullPointerException.class, () -> new AuthService(users, hasher, null));
    }
}
