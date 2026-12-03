package com.fleetops.ui.dispatcher;

/** A tab of the Dispatcher screen. */
public interface DispatcherTab {

    /** Called on the Swing thread each time the tab is selected. */
    void shown();
}
