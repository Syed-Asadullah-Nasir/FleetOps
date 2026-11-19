package com.fleetops.ui.dispatcher;

/**
 * A tab of the Dispatcher screen. {@link DispatcherDashboard} tells the tab when it is selected, so the tab
 * can load its lists again (another user or the clock may have changed the data) and, if it has a map,
 * take the shared map.
 */
public interface DispatcherTab {

    /** Called on the Swing thread each time the tab is selected. */
    void shown();
}
