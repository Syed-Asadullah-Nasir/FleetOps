package com.fleetops.ui.admin;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.auth.UserService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.RoleLabels;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;

/**
 * The Users tab: list the accounts, create one with exactly one role, edit it, change its role, deactivate
 * and reactivate it (FR-03, FR-04), and link a Vessel Operator to one vessel (FR-05). The rules of FR-84
 * (no own deactivation, no own role change, always one active Administrator) are enforced by
 * {@link UserService}; this tab shows the service's message and does not repeat them.
 */
public class UsersTab extends JPanel implements AdminTab {

    private static final long serialVersionUID = 1L;
    private static final int FORM_WIDTH = 380;

    private final transient UserService users;
    private final transient VesselService vessels;

    /** The users shown in the table. */
    private final RowTableModel<User> model;
    /** The user table. */
    private final JTable userTable;
    /** The username text field. */
    private final JTextField usernameField = new JTextField(18);
    /** The full name text field. */
    private final JTextField fullNameField = new JTextField(18);
    /** The role combo box. */
    private final JComboBox<Role> roleBox = new JComboBox<>(Role.values());
    /** The password password field. */
    private final JPasswordField passwordField = new JPasswordField(18);
    /** Shows the form title. */
    private final JLabel formTitle = UiKit.subheading("New user");
    /** The "New user" button. */
    private final JButton newButton = UiKit.secondary("New user");
    /** The "Create user" button. */
    private final JButton saveButton = UiKit.primary("Create user");
    /** The "Change role" button. */
    private final JButton roleButton = UiKit.secondary("Change role");
    /** The "Deactivate" button. */
    private final JButton activeButton = UiKit.danger("Deactivate");
    /** The "Set password" button. */
    private final JButton passwordButton = UiKit.secondary("Set password");
    /** The vessel combo box. */
    private final JComboBox<Vessel> vesselBox = new JComboBox<>();
    /** The "Save vessel link" button. */
    private final JButton linkButton = UiKit.secondary("Save vessel link");
    /** Shows the link hint. */
    private final JLabel linkHint = new JLabel(" ");

    private transient Map<Integer, Vessel> vesselOfOperator = new HashMap<>();
    private transient User editing;

    /**
     * Creates the tab. The accounts are loaded when the tab is shown.
     *
     * @param users the account service
     * @param vessels the vessel service, for the operator links
     */
    public UsersTab(UserService users, VesselService vessels) {
        super(new BorderLayout(12, 0));
        this.users = Objects.requireNonNull(users, "users");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("User name", User::getUsername),
                new RowTableModel.Column<>("Full name", User::getFullName),
                new RowTableModel.Column<>("Role", u -> RoleLabels.displayName(u.getRole())),
                new RowTableModel.Column<>("Status", u -> u.isActive() ? "Active" : "Deactivated"),
                new RowTableModel.Column<>("Vessel", this::vesselText)));
        userTable = new JTable(model);
        add(listCard(), BorderLayout.CENTER);
        add(formCard(), BorderLayout.EAST);
        userTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        newButton.addActionListener(e -> startNew());
        saveButton.addActionListener(e -> saveUser());
        roleButton.addActionListener(e -> changeRole());
        activeButton.addActionListener(e -> toggleActive());
        passwordButton.setToolTipText("Give the selected user a new password");
        passwordButton.addActionListener(e -> askNewPassword());
        linkButton.addActionListener(e -> saveLink());
        startNew();
    }

    private JComponent listCard() {
        JPanel card = UiKit.card();
        card.setLayout(new BorderLayout(0, 10));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(UiKit.heading("Users"), BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(newButton);
        buttons.add(passwordButton);
        buttons.add(activeButton);
        top.add(buttons, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);
        card.add(UiKit.scroll(userTable), BorderLayout.CENTER);
        return card;
    }

    private JComponent formCard() {
        JPanel card = UiKit.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setPreferredSize(new Dimension(FORM_WIDTH + 32, 10));
        roleBox.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                Object text = value instanceof Role role ? RoleLabels.displayName(role) : value;
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        vesselBox.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                Object text = value instanceof Vessel v ? v.getCode() + " " + v.getName() : "No vessel";
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        roleBox.addActionListener(e -> updateButtons());

        UiKit.Form form = new UiKit.Form()
                .add("User name", usernameField)
                .add("Full name", fullNameField)
                .add("Role", roleBox)
                .add("Password", passwordField);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        actions.setOpaque(false);
        actions.add(saveButton);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(roleButton);
        form.wide(actions);
        form.wide(UiKit.hint("The password is entered here for a new account and is stored as a salted hash. "
                + "Select a user in the list to edit it; \"Set password\" gives an existing user a new one.", FORM_WIDTH));

        UiKit.Form link = new UiKit.Form().add("Vessel", vesselBox);
        JPanel linkActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        linkActions.setOpaque(false);
        linkActions.add(linkButton);
        link.wide(linkActions);
        linkHint.setForeground(Theme.TEXT_MUTED);
        link.wide(linkHint);

        for (JComponent c : new JComponent[] {formTitle, form, (JComponent) Box.createVerticalStrut(18),
                UiKit.subheading("Operator's vessel"), link}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            card.add(c);
        }
        card.add(Box.createVerticalGlue());
        form.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        return card;
    }

    private String vesselText(User user) {
        Vessel vessel = vesselOfOperator.get(user.getUserId());
        return vessel == null ? "" : vessel.getCode() + " " + vessel.getName();
    }

    /** What the tab shows after a load. */
    private record Loaded(List<User> users, List<Vessel> vessels) {
    }

    /** Loads the accounts and vessels again in the background and keeps the selection if possible. */
    public void reload() {
        int keep = editing == null ? 0 : editing.getUserId();
        UiKit.run(this, () -> new Loaded(users.listUsers(), vessels.searchVessels(null, null, null)), loaded -> {
            Map<Integer, Vessel> links = new HashMap<>();
            vesselBox.removeAllItems();
            vesselBox.addItem(null);
            for (Vessel v : loaded.vessels()) {
                if (v.getOperator() != null) {
                    links.put(v.getOperator().getUserId(), v);
                }
                if (v.getStatus() != VesselStatus.RETIRED) {
                    vesselBox.addItem(v);
                }
            }
            vesselOfOperator = links;
            model.setRows(loaded.users());
            select(keep);
        });
    }

    private void select(int userId) {
        for (int i = 0; i < model.getRowCount(); i++) {
            if (model.rowAt(i).getUserId() == userId) {
                int view = userTable.convertRowIndexToView(i);
                userTable.setRowSelectionInterval(view, view);
                return;
            }
        }
        startNew();
    }

    private void showSelected() {
        User user = UiKit.selected(userTable, model);
        if (user == null) {
            return;
        }
        editing = user;
        formTitle.setText("Edit " + user.getUsername());
        usernameField.setText(user.getUsername());
        fullNameField.setText(user.getFullName());
        roleBox.setSelectedItem(user.getRole());
        passwordField.setText("");
        Vessel linked = vesselOfOperator.get(user.getUserId());
        vesselBox.setSelectedItem(linked);
        updateButtons();
    }

    private void startNew() {
        editing = null;
        userTable.clearSelection();
        formTitle.setText("New user");
        usernameField.setText("");
        fullNameField.setText("");
        roleBox.setSelectedItem(Role.DISPATCHER);
        passwordField.setText("");
        vesselBox.setSelectedItem(null);
        updateButtons();
    }

    private void updateButtons() {
        boolean creating = editing == null;
        saveButton.setText(creating ? "Create user" : "Save changes");
        passwordField.setEnabled(creating);
        roleButton.setEnabled(!creating && roleBox.getSelectedItem() != editing.getRole());
        activeButton.setEnabled(!creating);
        passwordButton.setEnabled(!creating);
        activeButton.setText(!creating && !editing.isActive() ? "Activate" : "Deactivate");
        boolean operator = !creating && editing.getRole() == Role.VESSEL_OPERATOR;
        vesselBox.setEnabled(operator);
        linkButton.setEnabled(operator);
        linkHint.setText(operator ? "Each operator is linked to at most one vessel."
                : "Only a saved Vessel Operator account can be linked to a vessel.");
    }

    /** Creates the account in the form, or saves the changed user name and full name (FR-03, FR-04). */
    public void saveUser() {
        String username = usernameField.getText();
        String fullName = fullNameField.getText();
        if (editing == null) {
            Role role = (Role) roleBox.getSelectedItem();
            String password = new String(passwordField.getPassword());
            passwordField.setText("");
            UiKit.run(this, () -> users.createUser(new User(username, null, fullName, role), password), saved -> {
                editing = saved;
                reload();
            });
        } else {
            int id = editing.getUserId();
            UiKit.run(this, () -> users.updateUser(id, username, fullName), saved -> reload());
        }
    }

    /**
     * Asks for a new password of the selected user twice and sets it (FR-04). The service checks the rule, the
     * match and the role; the password is never shown, logged or kept in the form.
     */
    private void askNewPassword() {
        if (editing == null) {
            return;
        }
        JPasswordField first = new JPasswordField(18);
        JPasswordField second = new JPasswordField(18);
        UiKit.Form form = new UiKit.Form().add("New password", first).add("Confirm password", second);
        int answer = javax.swing.JOptionPane.showConfirmDialog(this, form, "Set password for " + editing.getUsername(),
                javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE);
        char[] password = first.getPassword();
        char[] confirmation = second.getPassword();
        first.setText("");
        second.setText("");
        if (answer == javax.swing.JOptionPane.OK_OPTION) {
            setPasswordOfSelected(password, confirmation);
        }
        java.util.Arrays.fill(password, '\0');
        java.util.Arrays.fill(confirmation, '\0');
    }

    /**
     * Sends a new password of the selected user to the service in the background and says when it was set.
     *
     * @param password the new password
     * @param confirmation the same password again
     */
    void setPasswordOfSelected(char[] password, char[] confirmation) {
        if (editing == null) {
            return;
        }
        int id = editing.getUserId();
        String name = editing.getUsername();
        String pw = new String(password);
        String again = new String(confirmation);
        UiKit.call(this, () -> users.setPassword(id, pw, again), () -> {
            passwordMessage = "The new password of " + name + " is set. Tell the user in person.";
            if (showPasswordDialog) {
                UiKit.info(this, passwordMessage);
            }
        });
    }

    private transient String passwordMessage;
    /** Whether show password dialog. */
    private boolean showPasswordDialog = true;

    /** @return the message after the last password was set, or {@code null}, for tests */
    String passwordMessage() {
        return passwordMessage;
    }

    /** Leaves out the confirmation dialog after a password was set, for tests. */
    void hidePasswordDialogForTest() {
        showPasswordDialog = false;
    }

    private void changeRole() {
        if (editing == null) {
            return;
        }
        int id = editing.getUserId();
        Role role = (Role) roleBox.getSelectedItem();
        UiKit.call(this, () -> users.changeRole(id, role), this::reload);
    }

    private void toggleActive() {
        if (editing == null) {
            return;
        }
        int id = editing.getUserId();
        if (editing.isActive()) {
            if (!UiKit.confirm(this, "Deactivate " + editing.getUsername() + "? A deactivated user cannot log in.",
                    "Deactivate")) {
                return;
            }
            UiKit.call(this, () -> users.deactivate(id), this::reload);
        } else {
            UiKit.call(this, () -> users.activate(id), this::reload);
        }
    }

    private void saveLink() {
        if (editing == null) {
            return;
        }
        int userId = editing.getUserId();
        Vessel chosen = (Vessel) vesselBox.getSelectedItem();
        Vessel current = vesselOfOperator.get(userId);
        if (chosen == null && current == null) {
            return;
        }
        UiKit.call(this, () -> {
            if (chosen == null) {
                vessels.assignOperator(current.getVesselId(), 0);
            } else {
                vessels.assignOperator(chosen.getVesselId(), userId);
            }
        }, this::reload);
    }

    @Override
    public void shown() {
        reload();
    }

    /** @return the "Set password" button, for tests */
    JButton passwordButton() {
        return passwordButton;
    }

    /** @return the table of accounts, for tests */
    JTable table() {
        return userTable;
    }
}
