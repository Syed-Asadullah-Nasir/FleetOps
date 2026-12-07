package com.fleetops.observer;

/** Listens for fleet events (Observer pattern, NFR-16). */
@FunctionalInterface
public interface FleetEventListener {

    /** Called when an event is published. */
    void onEvent(FleetEvent fleetEvent);
}
