package com.fleetops.ui.frame;

import com.fleetops.domain.model.User;
import com.fleetops.service.auth.AuthService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.ErrorMessages;
import com.fleetops.ui.common.Html;
import com.fleetops.ui.common.LogoBadge;
import com.fleetops.ui.common.Theme;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/**
 * The login window (FR-01). It only collects the user name and password and shows the answer; the
 * checks, the lockout after five wrong passwords (NFR-27) and the messages come from
 * {@link AuthService}. The login runs in the background, because hashing the password takes a moment
 * (NFR-03), and every message is shown in plain words (NFR-06, NFR-28).
 */
public class LoginFrame extends JFrame {

    /** The smallest size the user can shrink the window to. */
    public static final Dimension MINIMUM_SIZE = new Dimension(560, 680);

    private static final long serialVersionUID = 1L;
    private static final int CARD_WIDTH = 440;
    private static final int TEXT_WIDTH = 360;

    private final transient AuthService auth;
    private final transient Consumer<User> onLoggedIn;
    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JLabel errorLabel = new JLabel();
    private final JButton signInButton = new JButton("Sign In");

    /**
     * Creates the login window; call {@link #setVisible(boolean)} to show it.
     *
     * @param auth checks the user name and password
     * @param onLoggedIn called on the Swing thread with the user after a successful login
     */
    public LoginFrame(AuthService auth, Consumer<User> onLoggedIn) {
        super("FleetOps – Sign In");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.onLoggedIn = Objects.requireNonNull(onLoggedIn, "onLoggedIn");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(MINIMUM_SIZE);
        setSize(960, 720);
        setLocationRelativeTo(null);

        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(Theme.BACKGROUND);
        page.add(buildCard());
        setContentPane(page);
        getRootPane().setDefaultButton(signInButton);
        signInButton.addActionListener(e -> onLogin());
    }

    private JComponent buildCard() {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Theme.SURFACE);
        card.setBorder(new CompoundBorder(new LineBorder(Theme.BORDER), new EmptyBorder(36, 40, 32, 40)));
        card.setPreferredSize(new Dimension(CARD_WIDTH, 560));

        card.add(centered(new LogoBadge(88)));
        card.add(Box.createVerticalStrut(14));
        JLabel title = new JLabel("FleetOps", SwingConstants.CENTER);
        title.setFont(Theme.font(Font.BOLD, 28));
        title.setForeground(Theme.TEXT);
        card.add(centered(title));
        JLabel subtitle = new JLabel("Ship voyage planning and monitoring", SwingConstants.CENTER);
        subtitle.setForeground(Theme.TEXT_MUTED);
        card.add(centered(subtitle));
        card.add(Box.createVerticalStrut(28));

        card.add(fieldLabel("USERNAME"));
        card.add(field(usernameField));
        card.add(Box.createVerticalStrut(14));
        card.add(fieldLabel("PASSWORD"));
        card.add(field(passwordField));
        card.add(Box.createVerticalStrut(14));

        errorLabel.setOpaque(true);
        errorLabel.setBackground(Theme.ERROR_BACKGROUND);
        errorLabel.setForeground(Theme.ERROR);
        errorLabel.setBorder(new CompoundBorder(new LineBorder(Theme.ERROR), new EmptyBorder(8, 12, 8, 12)));
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        errorLabel.setVisible(false);
        card.add(errorLabel);
        card.add(Box.createVerticalStrut(14));

        signInButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        signInButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        signInButton.setPreferredSize(new Dimension(TEXT_WIDTH, 42));
        signInButton.setBackground(Theme.PRIMARY);
        signInButton.setForeground(java.awt.Color.WHITE);
        signInButton.setFont(Theme.font(Font.BOLD, 14));
        card.add(signInButton);
        card.add(Box.createVerticalStrut(14));

        JLabel hint = new JLabel(Html.wrap("After 5 failed attempts the account is locked for 5 minutes.", TEXT_WIDTH),
                SwingConstants.CENTER);
        hint.setForeground(Theme.TEXT_MUTED);
        hint.setFont(Theme.font(Font.PLAIN, 12));
        card.add(centered(hint));
        return card;
    }

    private static JComponent centered(JComponent component) {
        component.setAlignmentX(Component.CENTER_ALIGNMENT);
        return component;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 11));
        label.setForeground(Theme.TEXT_MUTED);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JComponent field(JTextField field) {
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        field.setPreferredSize(new Dimension(TEXT_WIDTH, 38));
        return field;
    }

    /**
     * Signs the user in with what is typed in the fields. The fields are locked while the login runs. On
     * success the {@code onLoggedIn} callback is called; on failure the plain message appears above the
     * button and the password field is emptied.
     */
    public void onLogin() {
        String username = usernameField.getText();
        String password = new String(passwordField.getPassword());
        hideError();
        setBusy(true);
        Background.run(() -> auth.login(username, password), user -> {
            passwordField.setText("");
            setBusy(false);
            onLoggedIn.accept(user);
        }, error -> {
            ErrorDialogs.logIfUnexpected(error);
            passwordField.setText("");
            setBusy(false);
            showError(ErrorMessages.messageFor(error));
            (usernameField.getText().isBlank() ? usernameField : passwordField).requestFocusInWindow();
        });
    }

    private void setBusy(boolean busy) {
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        signInButton.setEnabled(!busy);
        signInButton.setText(busy ? "Signing in…" : "Sign In");
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void showError(String message) {
        errorLabel.setText(Html.wrap(message, TEXT_WIDTH - 30));
        errorLabel.setVisible(true);
        revalidate();
        repaint();
    }

    private void hideError() {
        errorLabel.setVisible(false);
    }

    /**
     * Returns the message now shown above the button, for tests.
     *
     * @return the text of the error banner, or an empty string if no error is shown
     */
    String shownError() {
        return errorLabel.isVisible() ? errorLabel.getText() : "";
    }

    /**
     * Sets the typed text, for tests.
     *
     * @param username the user name
     * @param password the password
     */
    void fill(String username, String password) {
        usernameField.setText(username);
        passwordField.setText(password);
    }

    /**
     * Tells whether the fields and the button are locked, for tests.
     *
     * @return {@code true} while a login is running
     */
    boolean isBusy() {
        return !signInButton.isEnabled();
    }
}
