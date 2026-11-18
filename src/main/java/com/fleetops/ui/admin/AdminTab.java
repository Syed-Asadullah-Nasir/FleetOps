package com.fleetops.ui.admin;

/**
 * A tab of the Administrator screen. {@link AdminPanel} tells the tab when it is selected, so the tab can
 * load its lists again (another tab or another user may have changed the data) and, if it has a map,
 * take the shared map.
 */
interface AdminTab {

    /** Called on the Swing thread each time the tab is selected. */
    void shown();
}
