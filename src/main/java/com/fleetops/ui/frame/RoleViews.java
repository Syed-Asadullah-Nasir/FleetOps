package com.fleetops.ui.frame;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.ui.common.RoleHomePanel;
import javax.swing.JComponent;

/** Decides which screen a role sees in the main window (FR-02, NFR-05). */
@FunctionalInterface
public interface RoleViews {

    /** Builds the screen of a role. */
    JComponent create(Role role, User user);

    /** Returns views that show a welcome page for every role. */
    static RoleViews placeholders() {
        return (role, user) -> new RoleHomePanel(user);
    }
}
