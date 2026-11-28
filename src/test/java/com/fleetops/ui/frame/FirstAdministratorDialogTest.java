package com.fleetops.ui.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.AppLogging;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.auth.AdminBootstrap;
import java.awt.GraphicsEnvironment;
import java.util.Optional;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The first-start dialog with a mocked {@link AdminBootstrap}; skipped when there is no display. */
@Tag("ui")
class FirstAdministratorDialogTest {

    private AdminBootstrap bootstrap;
    private FirstAdministratorDialog dialog;

    @BeforeEach
    void setUp() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");
        bootstrap = mock(AdminBootstrap.class);
        SwingUtilities.invokeAndWait(() -> dialog = new FirstAdministratorDialog(bootstrap));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (dialog != null) {
            SwingUtilities.invokeAndWait(dialog::dispose);
        }
    }

    private void create(String username, String password, String confirmation) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            dialog.fill(username, password, confirmation);
            dialog.onCreate();
        });
        for (int i = 0; i < 200; i++) {
            boolean[] busy = new boolean[1];
            SwingUtilities.invokeAndWait(() -> busy[0] = dialog.isBusy());
            if (!busy[0]) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("The creation did not finish");
    }

    private String shownError() throws Exception {
        String[] text = new String[1];
        SwingUtilities.invokeAndWait(() -> text[0] = dialog.shownError());
        return text[0];
    }

    @Test
    void successCreatesTheAccountAndMarksTheDialogAsCreated() throws Exception {
        User admin = new User("boss", "hash", AdminBootstrap.FULL_NAME, Role.ADMINISTRATOR);
        when(bootstrap.createFirstAdministrator("boss", "first-pw", "first-pw")).thenReturn(Optional.of(admin));

        create("boss", "first-pw", "first-pw");

        assertTrue(dialog.wasCreated());
        verify(bootstrap).createFirstAdministrator("boss", "first-pw", "first-pw");
    }

    @Test
    void mismatchedPasswordsShowThePlainMessageAndCreateNothing() throws Exception {
        when(bootstrap.createFirstAdministrator(any(), any(), any()))
                .thenThrow(new ValidationException("confirmation", "The two passwords are not the same."));

        create("boss", "one", "two");

        assertFalse(dialog.wasCreated());
        assertTrue(shownError().contains("The two passwords are not the same."));
    }

    @Test
    void blankPasswordShowsTheMessageOfTheService() throws Exception {
        when(bootstrap.createFirstAdministrator(any(), any(), any()))
                .thenThrow(new ValidationException("password", "Please enter a password."));

        create("boss", "", "");

        assertFalse(dialog.wasCreated());
        assertTrue(shownError().contains("Please enter a password."));
    }

    @Test
    void anAccountThatAlreadyExistsIsReportedAndNothingIsCreated() throws Exception {
        when(bootstrap.createFirstAdministrator(any(), any(), any())).thenReturn(Optional.empty());

        create("boss", "pw", "pw");

        assertFalse(dialog.wasCreated());
        assertTrue(shownError().contains("already exists"));
    }

    @Test
    void unexpectedErrorShowsOnlyThePlainMessage() throws Exception {
        when(bootstrap.createFirstAdministrator(any(), any(), any()))
                .thenThrow(new IllegalStateException("insert into users failed"));

        create("boss", "pw", "pw");

        String shown = shownError();
        assertTrue(shown.contains(AppLogging.USER_MESSAGE));
        assertFalse(shown.contains("insert"));
    }

    @Test
    void cancelClosesWithoutCreatingAnything() throws Exception {
        SwingUtilities.invokeAndWait(dialog::dispose);

        assertFalse(dialog.wasCreated());
    }

    @Test
    void dialogHasASensibleMinimumSize() {
        assertEquals(FirstAdministratorDialog.MINIMUM_SIZE, dialog.getMinimumSize());
        assertTrue(dialog.getWidth() >= FirstAdministratorDialog.MINIMUM_SIZE.width);
        assertTrue(dialog.getHeight() >= FirstAdministratorDialog.MINIMUM_SIZE.height);
    }
}
