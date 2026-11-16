package com.fleetops.ui.frame;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.ui.common.RoleHomePanel;
import javax.swing.JComponent;

/**
 * Decides which screen a role sees in the main window (FR-02, NFR-05). {@link MainFrame} asks it for
 * the screen of the logged-in user's role. The administrator, dispatcher and operator screens are added
 * to it as they are built; until then {@link #placeholders()} gives every role a welcome page.
 */
@FunctionalInterface
public interface RoleViews {

    /**
     * Builds the screen of a role. Called on the Swing thread.
     *
     * @param role the role of the user
     * @param user the logged-in user
     * @return the screen to show in the main window
     */
    JComponent create(Role role, User user);

    /**
     * Returns views that show a welcome page for every role.
     *
     * @return the placeholder views
     */
    static RoleViews placeholders() {
        return (role, user) -> new RoleHomePanel(user);
    }
}
