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

/** The main window after login (FR-02, FR-06). */
public class MainFrame extends JFrame {

    public static final Dimension MINIMUM_SIZE = new Dimension(1024, 680);

    private static final long serialVersionUID = 1L;
    private static final Dimension PREFERRED_SIZE = new Dimension(1280, 800);

    private final transient User currentUser;
    private final transient RoleViews views;
    private final transient Runnable onLogoutAction;
    private final JButton logoutButton = new JButton("Log out");
    private JComponent roleView;
    private boolean loggingOut;

    /** Creates the main window and shows the screen of the user's role; call setVisible() to show it. */
    public MainFrame(User user, RoleViews views, Runnable onLogout) {
        this(user, views, onLogout, null);
    }

    /** Creates the main window with a status bar. */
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

    static String signedInText(User user) {
        return "Signed in as " + user.getUsername() + " (" + RoleLabels.displayName(user.getRole()) + ")";
    }

    /** Shows the screen of a role in the window and puts the role's console name in the window title. */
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

    /** Logs out (FR-06): locks the button and hands over to the onLogout callback. */
    public void onLogout() {
        if (loggingOut) {
            return;
        }
        loggingOut = true;
        logoutButton.setEnabled(false);
        onLogoutAction.run();
    }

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
