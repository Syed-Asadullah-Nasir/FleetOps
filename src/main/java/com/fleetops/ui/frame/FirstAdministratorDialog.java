package com.fleetops.ui.frame;

import com.fleetops.service.auth.AdminBootstrap;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.ErrorMessages;
import com.fleetops.ui.common.FixedWidthPanel;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.common.LogoBadge;
import com.fleetops.ui.common.Theme;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.util.Objects;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/**
 * Asks for the user name and password of the first Administrator when the system has no account yet
 * (FR-03). It only collects the input; {@link AdminBootstrap} checks it and saves the account. The
 * password is never shown, printed or logged, and there is no default password. Closing the dialog or
 * pressing Cancel creates nothing, and the caller then ends the program.
 */
public class FirstAdministratorDialog extends JDialog {

    /** The smallest size the user can shrink the dialog to. */
    public static final Dimension MINIMUM_SIZE = new Dimension(480, 520);

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 380;

    private final transient AdminBootstrap bootstrap;
    /** The username text field. */
    private final JTextField usernameField = new JTextField();
    /** The password password field. */
    private final JPasswordField passwordField = new JPasswordField();
    /** The confirmation password field. */
    private final JPasswordField confirmationField = new JPasswordField();
    /** The error label. */
    private final WrappedLabel errorLabel = new WrappedLabel(TEXT_WIDTH);
    /** The error row. */
    private final JComponent errorRow = new FixedWidthPanel(errorLabel, TEXT_WIDTH);
    /** The "Create Administrator" button. */
    private final JButton createButton = new JButton("Create Administrator");
    /** The "Cancel" button. */
    private final JButton cancelButton = new JButton("Cancel");
    /** Whether created. */
    private boolean created;

    /**
     * Creates the dialog; {@link #showDialog(AdminBootstrap)} is the usual way to use it.
     *
     * @param bootstrap checks the input and creates the account
     */
    public FirstAdministratorDialog(AdminBootstrap bootstrap) {
        super((java.awt.Frame) null, "FleetOps – First Start", true);
        this.bootstrap = Objects.requireNonNull(bootstrap, "bootstrap");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(MINIMUM_SIZE);
        setContentPane(buildContent());
        getRootPane().setDefaultButton(createButton);
        createButton.addActionListener(e -> onCreate());
        cancelButton.addActionListener(e -> dispose());
        pack();
        setSize(Math.max(getWidth(), MINIMUM_SIZE.width), Math.max(getHeight(), MINIMUM_SIZE.height));
        setLocationRelativeTo(null);
    }

    /**
     * Shows the dialog and waits until it is closed. Must be called on the Swing thread.
     *
     * @param bootstrap checks the input and creates the account
     * @return {@code true} if the first Administrator was created, {@code false} if the user cancelled
     */
    public static boolean showDialog(AdminBootstrap bootstrap) {
        FirstAdministratorDialog dialog = new FirstAdministratorDialog(bootstrap);
        dialog.setVisible(true);
        return dialog.wasCreated();
    }

    /**
     * Tells whether the account was created.
     *
     * @return {@code true} after a successful creation
     */
    public boolean wasCreated() {
        return created;
    }

    private JComponent buildContent() {
        JPanel page = new JPanel(new java.awt.GridBagLayout());
        page.setBackground(Theme.BACKGROUND);
        page.setBorder(new EmptyBorder(16, 16, 16, 16));

        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Theme.SURFACE);
        card.setBorder(new CompoundBorder(new LineBorder(Theme.BORDER), new EmptyBorder(28, 36, 28, 36)));

        LogoBadge logo = new LogoBadge(64);
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(logo);
        card.add(Box.createVerticalStrut(10));
        JLabel title = new JLabel("Create first administrator", SwingConstants.CENTER);
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.TEXT);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(title);
        card.add(Box.createVerticalStrut(6));
        WrappedLabel intro = new WrappedLabel(
                "FleetOps has no accounts yet. Choose the user name and password of the first Administrator. "
                        + "You can create the other accounts after you sign in.", TEXT_WIDTH);
        intro.setHorizontalAlignment(SwingConstants.CENTER);
        intro.setForeground(Theme.TEXT_MUTED);
        intro.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(intro);
        card.add(Box.createVerticalStrut(18));

        card.add(row(fieldLabel("USERNAME")));
        card.add(row(field(usernameField)));
        card.add(Box.createVerticalStrut(12));
        card.add(row(fieldLabel("PASSWORD")));
        card.add(row(field(passwordField)));
        card.add(Box.createVerticalStrut(12));
        card.add(row(fieldLabel("CONFIRM PASSWORD")));
        card.add(row(field(confirmationField)));
        card.add(Box.createVerticalStrut(12));

        errorLabel.setOpaque(true);
        errorLabel.setBackground(Theme.ERROR_BACKGROUND);
        errorLabel.setForeground(Theme.ERROR);
        errorLabel.setBorder(new CompoundBorder(new LineBorder(Theme.ERROR), new EmptyBorder(8, 12, 8, 12)));
        errorRow.setVisible(false);
        card.add(errorRow);
        card.add(Box.createVerticalStrut(12));

        createButton.setFont(Theme.font(Font.BOLD, 14));
        createButton.setPreferredSize(new Dimension(TEXT_WIDTH, 40));
        card.add(row(createButton));
        card.add(Box.createVerticalStrut(8));
        cancelButton.setPreferredSize(new Dimension(TEXT_WIDTH, 36));
        card.add(row(cancelButton));

        page.add(card);
        return page;
    }

    private static JComponent row(JComponent component) {
        return new FixedWidthPanel(component, TEXT_WIDTH);
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 11));
        label.setForeground(Theme.TEXT_MUTED);
        return label;
    }

    private static JComponent field(JTextField field) {
        field.setPreferredSize(new Dimension(TEXT_WIDTH, 36));
        return field;
    }

    /**
     * Creates the account from what is typed. The fields are locked while it runs. On success the dialog
     * closes; on failure the plain message appears above the buttons and the passwords are emptied.
     */
    public void onCreate() {
        String username = usernameField.getText();
        String password = new String(passwordField.getPassword());
        String confirmation = new String(confirmationField.getPassword());
        errorRow.setVisible(false);
        setBusy(true);
        Background.run(() -> bootstrap.createFirstAdministrator(username, password, confirmation), result -> {
            setBusy(false);
            if (result.isPresent()) {
                created = true;
                dispose();
            } else {
                showError("An account already exists, so no new Administrator was created.");
            }
        }, error -> {
            ErrorDialogs.logIfUnexpected(error);
            passwordField.setText("");
            confirmationField.setText("");
            setBusy(false);
            showError(ErrorMessages.messageFor(error));
        });
    }

    private void setBusy(boolean busy) {
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        confirmationField.setEnabled(!busy);
        createButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
        createButton.setText(busy ? "Creating…" : "Create Administrator");
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void showError(String message) {
        errorLabel.setPlainText(message);
        errorRow.setVisible(true);
        revalidate();
        repaint();
    }

    /**
     * Returns the message now shown above the buttons, for tests.
     *
     * @return the text of the error banner, or an empty string if none is shown
     */
    String shownError() {
        return errorRow.isVisible() ? errorLabel.getText() : "";
    }

    /**
     * Sets the typed text, for tests.
     *
     * @param username the user name
     * @param password the password
     * @param confirmation the repeated password
     */
    void fill(String username, String password, String confirmation) {
        usernameField.setText(username);
        passwordField.setText(password);
        confirmationField.setText(confirmation);
    }

    /**
     * Tells whether the dialog is waiting for the account to be saved, for tests.
     *
     * @return {@code true} while the buttons are locked
     */
    boolean isBusy() {
        return !createButton.isEnabled();
    }
}
