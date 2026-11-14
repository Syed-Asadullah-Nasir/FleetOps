package com.fleetops.observer;

/**
 * Something that wants to be told when a {@link FleetEvent} happens, for example an alert panel or
 * the live map (Observer pattern, NFR-16).
 *
 * <p>{@link #onEvent(FleetEvent)} is called on the thread that published the event, which can be
 * any thread, for example the one that runs the simulated clock. A Swing listener must therefore
 * not touch Swing components directly; it hands the work to the Swing thread with
 * {@code SwingUtilities.invokeLater} (NFR-03). A listener should return quickly, because the next
 * listener and the publisher wait for it.
 */
@FunctionalInterface
public interface FleetEventListener {

    /**
     * Called when an event is published.
     *
     * @param fleetEvent the event; its payload must be treated as read-only
     */
    void onEvent(FleetEvent fleetEvent);
}
