package com.fleetops.ui.frame;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.service.admin.StatusService;
import com.fleetops.ui.common.LogoBadge;
import com.fleetops.ui.common.RoleLabels;
import com.fleetops.ui.common.Theme;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The main window after login (FR-02, FR-06). It shows a header with the logged-in user and a Logout
 * button, and below it the screen of the user's role, so each role only gets the screen made for it
 * (NFR-05). It holds no business logic: which screen a role gets comes from {@link RoleViews}, and what
 * logging out does comes from the {@code onLogout} callback.
 */
public class MainFrame extends JFrame {

    /** The smallest size the user can shrink the window to. */
    public static final Dimension MINIMUM_SIZE = new Dimension(1024, 680);

    private static final long serialVersionUID = 1L;
    private static final Dimension PREFERRED_SIZE = new Dimension(1280, 800);

    private final transient User currentUser;
    private final transient RoleViews views;
    private final transient Runnable onLogoutAction;
    /** The "Log out" button. */
    private final JButton logoutButton = new JButton("Log out");
    /** The role view. */
    private JComponent roleView;
    /** Whether logging out. */
    private boolean loggingOut;

    /**
     * Creates the main window and shows the screen of the user's role; call {@link #setVisible(boolean)}
     * to show it.
     *
     * @param user the logged-in user
     * @param views builds the screen of each role
     * @param onLogout called on the Swing thread when the user presses Log out; it ends the session and
     *        shows the login window again
     */
    public MainFrame(User user, RoleViews views, Runnable onLogout) {
        this(user, views, onLogout, null);
    }

    /**
     * Creates the main window with a status bar at the bottom (approved extension): the simulation clock, the
     * active restricted areas and the database state.
     *
     * @param user the logged-in user
     * @param views builds the screen of each role
     * @param onLogout called on the Swing thread when the user presses Log out
     * @param status where the status bar reads its state, or {@code null} for a window without a status bar
     */
    public MainFrame(User user, RoleViews views, Runnable onLogout, StatusService status) {
        super();
        this.currentUser = Objects.requireNonNull(user, "user");
        this.views = Objects.requireNonNull(views, "views");
        this.onLogoutAction = Objects.requireNonNull(onLogout, "onLogout");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(MINIMUM_SIZE);
        setSize(fitToScreen(PREFERRED_SIZE));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        if (status != null) {
            add(new StatusBar(status), BorderLayout.SOUTH);
        }
        logoutButton.addActionListener(e -> onLogout());
        showRoleView(user.getRole());
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.SURFACE);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));
        left.setOpaque(false);
        left.add(new LogoBadge(32));
        JLabel name = new JLabel("FleetOps");
        name.setFont(Theme.font(Font.BOLD, 18));
        name.setForeground(Theme.PRIMARY);
        left.add(name);
        header.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 10));
        right.setOpaque(false);
        JLabel signedIn = new JLabel(signedInText(currentUser));
        signedIn.setForeground(Theme.TEXT_MUTED);
        right.add(signedIn);
        right.add(logoutButton);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    /**
     * Returns the text of the header that tells who is logged in, for example
     * {@code Signed in as dispatcher1 (Dispatcher)}.
     *
     * @param user the logged-in user
     * @return the text
     */
    static String signedInText(User user) {
        return "Signed in as " + user.getUsername() + " (" + RoleLabels.displayName(user.getRole()) + ")";
    }

    /**
     * Shows the screen of a role in the window and puts the role's console name in the window title.
     *
     * @param role the role whose screen is shown
     */
    public final void showRoleView(Role role) {
        Objects.requireNonNull(role, "role");
        if (roleView != null) {
            remove(roleView);
        }
        roleView = views.create(role, currentUser);
        add(roleView, BorderLayout.CENTER);
        setTitle("FleetOps – " + RoleLabels.consoleName(role));
        revalidate();
        repaint();
    }

    /**
     * Logs out (FR-06): locks the button and hands over to the {@code onLogout} callback. A second call
     * does nothing, so the session is ended only once.
     */
    public void onLogout() {
        if (loggingOut) {
            return;
        }
        loggingOut = true;
        logoutButton.setEnabled(false);
        onLogoutAction.run();
    }

    /**
     * Returns the screen now shown for the role, for tests.
     *
     * @return the role's screen
     */
    JComponent currentView() {
        return roleView;
    }

    private static Dimension fitToScreen(Dimension wanted) {
        if (GraphicsEnvironment.isHeadless()) {
            return wanted;
        }
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        return new Dimension(Math.min(wanted.width, screen.width), Math.min(wanted.height, screen.height));
    }
}
