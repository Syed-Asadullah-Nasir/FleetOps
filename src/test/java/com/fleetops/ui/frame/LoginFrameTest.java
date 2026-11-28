package com.fleetops.ui.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.AppLogging;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.repository.UserRepository;
import com.fleetops.security.PasswordHasher;
import com.fleetops.service.auth.AuthService;
import com.fleetops.testsupport.MutableClock;
import java.awt.GraphicsEnvironment;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The login window with the real {@link AuthService}; skipped when there is no display. */
@Tag("ui")
class LoginFrameTest {

    private final PasswordHasher hasher = new PasswordHasher(4);
    private UserRepository users;
    private AtomicReference<User> loggedIn;
    private LoginFrame frame;
    /** The service's clock, so the lockout texts do not depend on how fast the test runs (NFR-27). */
    private final MutableClock clock = new MutableClock(LocalDateTime.of(2026, 3, 2, 9, 0));

    @BeforeEach
    void setUp() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");
        users = mock(UserRepository.class);
        loggedIn = new AtomicReference<>();
        SwingUtilities.invokeAndWait(
                () -> frame = new LoginFrame(new AuthService(users, hasher, clock), loggedIn::set));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (frame != null) {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    private void signIn(String username, String password) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.fill(username, password);
            frame.onLogin();
        });
        for (int i = 0; i < 200; i++) {
            boolean[] busy = new boolean[1];
            SwingUtilities.invokeAndWait(() -> busy[0] = frame.isBusy());
            if (!busy[0]) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("The login did not finish");
    }

    private String shownError() throws Exception {
        String[] text = new String[1];
        SwingUtilities.invokeAndWait(() -> text[0] = frame.shownError());
        return text[0];
    }

    @Test
    void rightPasswordCallsBackWithTheUser() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        when(users.findByUsername("ada")).thenReturn(ada);

        signIn("ada", "ada-pw");

        assertEquals(ada, loggedIn.get());
        assertEquals("", shownError());
    }

    @Test
    void wrongPasswordShowsThePlainMessageAndDoesNotLogIn() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        when(users.findByUsername("ada")).thenReturn(ada);

        signIn("ada", "wrong");

        assertNull(loggedIn.get());
        assertTrue(shownError().contains(AuthService.INVALID_CREDENTIALS));
    }

    @Test
    void emptyUserNameAsksForIt() throws Exception {
        signIn("", "x");

        assertTrue(shownError().contains("Please enter your user name."));
    }

    @Test
    void lockedAccountShowsHowManyMinutesToWait() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        ada.setLockedUntil(clock.localNow().plusMinutes(5));
        when(users.findByUsername("ada")).thenReturn(ada);

        signIn("ada", "ada-pw");

        assertNull(loggedIn.get());
        String shown = shownError();
        assertTrue(shown.contains("Please try again in 5 minutes."), shown);
    }

    @Test
    void lockedAccountWithLessThanAMinuteLeftSaysOneMinute() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        ada.setLockedUntil(clock.localNow().plusSeconds(20));
        when(users.findByUsername("ada")).thenReturn(ada);

        signIn("ada", "ada-pw");

        assertTrue(shownError().contains("try again in 1 minute."));
    }

    @Test
    void fifthWrongPasswordBlocksTheAccountAndTheNextTryShowsTheWait() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        when(users.findByUsername("ada")).thenReturn(ada);
        when(users.save(ada)).thenReturn(ada);

        for (int i = 0; i < AuthService.MAX_FAILED_ATTEMPTS; i++) {
            signIn("ada", "wrong");
        }

        assertTrue(shownError().contains("try again in 5 minutes"), shownError());
        signIn("ada", "ada-pw");
        assertNull(loggedIn.get());
        assertTrue(shownError().contains("try again in"));
    }

    @Test
    void unexpectedErrorShowsOnlyThePlainMessage() throws Exception {
        when(users.findByUsername("ada")).thenThrow(new IllegalStateException("table 'users' is missing"));

        signIn("ada", "ada-pw");

        String shown = shownError();
        assertTrue(shown.contains(AppLogging.USER_MESSAGE));
        assertFalse(shown.contains("users"));
        assertFalse(shown.contains("Exception"));
    }

    @Test
    void deactivatedAccountIsExplainedOnlyAfterTheRightPassword() throws Exception {
        User ada = new User("ada", hasher.hash("ada-pw"), "Ada Admin", Role.ADMINISTRATOR);
        ada.setActive(false);
        when(users.findByUsername("ada")).thenReturn(ada);

        signIn("ada", "ada-pw");

        assertTrue(shownError().contains("deactivated"));
    }

    @Test
    void windowHasASensibleMinimumSize() throws Exception {
        assertEquals(LoginFrame.MINIMUM_SIZE, frame.getMinimumSize());
        assertTrue(frame.getWidth() >= LoginFrame.MINIMUM_SIZE.width);
        assertTrue(frame.getHeight() >= LoginFrame.MINIMUM_SIZE.height);
    }
}
