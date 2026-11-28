package com.fleetops.ui.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.service.admin.StatusService;
import com.fleetops.ui.common.RoleHomePanel;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The main window and its role routing; skipped when there is no display. */
@Tag("ui")
class MainFrameTest {

    private MainFrame frame;

    @BeforeEach
    void checkDisplay() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (frame != null) {
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    private static User user(Role role) {
        return new User(role.name().toLowerCase(), "hash", "Test " + role, role);
    }

    private MainFrame open(User user, RoleViews views, Runnable onLogout) throws Exception {
        SwingUtilities.invokeAndWait(() -> frame = new MainFrame(user, views, onLogout));
        return frame;
    }

    @Test
    void aStatusBarAtTheBottomIsShownOnlyWhenAStatusServiceIsGiven() throws Exception {
        StatusService status = org.mockito.Mockito.mock(StatusService.class);
        org.mockito.Mockito.when(status.current()).thenReturn(new StatusService.Status(false, 600, 1, true));

        open(user(Role.DISPATCHER), RoleViews.placeholders(), () -> { });
        assertEquals(0, countStatusBars());
        SwingUtilities.invokeAndWait(frame::dispose);
        SwingUtilities.invokeAndWait(() -> frame = new MainFrame(user(Role.ADMINISTRATOR), RoleViews.placeholders(),
                () -> { }, status));

        assertEquals(1, countStatusBars());
    }

    private int countStatusBars() {
        int count = 0;
        for (java.awt.Component c : frame.getContentPane().getComponents()) {
            if (c instanceof StatusBar) {
                count++;
            }
        }
        return count;
    }

    @Test
    void eachRoleGetsItsOwnConsoleTitleAndHomePage() throws Exception {
        String[] titles = {"FleetOps \u2013 Administrator Console", "FleetOps \u2013 Dispatcher Console",
                "FleetOps \u2013 Vessel Operator Console"};
        Role[] roles = {Role.ADMINISTRATOR, Role.DISPATCHER, Role.VESSEL_OPERATOR};
        for (int i = 0; i < roles.length; i++) {
            open(user(roles[i]), RoleViews.placeholders(), () -> { });

            assertEquals(titles[i], frame.getTitle());
            assertInstanceOf(RoleHomePanel.class, frame.currentView());
            SwingUtilities.invokeAndWait(frame::dispose);
        }
    }

    @Test
    void viewsAreAskedForTheRoleOfTheLoggedInUser() throws Exception {
        List<Role> asked = new ArrayList<>();
        JPanel custom = new JPanel();

        open(user(Role.DISPATCHER), (role, u) -> {
            asked.add(role);
            return custom;
        }, () -> { });

        assertEquals(List.of(Role.DISPATCHER), asked);
        assertSame(custom, frame.currentView());
    }

    @Test
    void showingAnotherRoleViewReplacesTheScreen() throws Exception {
        open(user(Role.ADMINISTRATOR), (role, u) -> new JPanel(), () -> { });
        JPanel first = (JPanel) frame.currentView();

        SwingUtilities.invokeAndWait(() -> frame.showRoleView(Role.DISPATCHER));

        assertTrue(frame.currentView() != first);
        assertEquals(1, java.util.Arrays.stream(frame.getContentPane().getComponents())
                .filter(c -> c == frame.currentView()).count());
        assertEquals("FleetOps \u2013 Dispatcher Console", frame.getTitle());
    }

    @Test
    void logoutCallsTheCallbackOnceEvenIfPressedTwice() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        open(user(Role.VESSEL_OPERATOR), RoleViews.placeholders(), calls::incrementAndGet);

        SwingUtilities.invokeAndWait(() -> {
            frame.onLogout();
            frame.onLogout();
        });

        assertEquals(1, calls.get());
    }

    @Test
    void headerTellsWhoIsLoggedIn() {
        assertEquals("Signed in as dispatcher (Dispatcher)", MainFrame.signedInText(user(Role.DISPATCHER)));
        assertEquals("Signed in as vessel_operator (Vessel Operator)",
                MainFrame.signedInText(user(Role.VESSEL_OPERATOR)));
    }

    @Test
    void windowHasASensibleMinimumSize() throws Exception {
        open(user(Role.ADMINISTRATOR), RoleViews.placeholders(), () -> { });

        assertEquals(MainFrame.MINIMUM_SIZE, frame.getMinimumSize());
        assertTrue(frame.getWidth() >= MainFrame.MINIMUM_SIZE.width
                || frame.getWidth() == java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getMaximumWindowBounds().width);
    }

    @Test
    void homePageGreetsTheUserByFullName() throws Exception {
        open(user(Role.ADMINISTRATOR), RoleViews.placeholders(), () -> { });

        boolean greeted = false;
        for (java.awt.Component c : allComponents(frame.currentView())) {
            if (c instanceof JLabel label && label.getText() != null && label.getText().contains("Welcome, Test ADMINISTRATOR")) {
                greeted = true;
            }
        }
        assertTrue(greeted);
    }

    private static List<java.awt.Component> allComponents(java.awt.Container root) {
        List<java.awt.Component> all = new ArrayList<>();
        for (java.awt.Component c : root.getComponents()) {
            all.add(c);
            if (c instanceof java.awt.Container container) {
                all.addAll(allComponents(container));
            }
        }
        return all;
    }
}
