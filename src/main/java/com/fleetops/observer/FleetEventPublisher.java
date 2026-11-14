package com.fleetops.observer;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Passes events from services to everything that has subscribed (Observer pattern, NFR-16).
 *
 * <p>Services publish events instead of calling the user interface, so the service layer does not
 * depend on Swing and new listeners can be added without changing a service. One publisher is
 * created at start-up and given to every service that announces changes.
 *
 * <p>An event is delivered right away on the publishing thread, to the listeners in the order in
 * which they subscribed, so changes reach the screen without delay (NFR-02, FR-43). Threads may
 * subscribe, unsubscribe and publish at the same time. A listener may unsubscribe itself while it
 * is being called. If a listener throws, the error is logged and the remaining listeners still get
 * the event, so one broken screen cannot stop an alert from reaching the others or make a service
 * method fail (NFR-28).
 */
public class FleetEventPublisher {

    private static final Logger LOGGER = Logger.getLogger(FleetEventPublisher.class.getName());

    private final CopyOnWriteArrayList<FleetEventListener> listeners = new CopyOnWriteArrayList<>();

    /**
     * Creates a publisher without listeners.
     */
    public FleetEventPublisher() {
        // nothing to set up
    }

    /**
     * Subscribes a listener to all following events. Subscribing a listener that is already
     * subscribed has no effect, so it still gets each event only once.
     *
     * @param fleetEventListener the listener
     * @throws NullPointerException if {@code fleetEventListener} is {@code null}
     */
    public void subscribe(FleetEventListener fleetEventListener) {
        Objects.requireNonNull(fleetEventListener, "fleetEventListener");
        listeners.addIfAbsent(fleetEventListener);
    }

    /**
     * Unsubscribes a listener, so it gets no more events. Does nothing if it is not subscribed.
     *
     * @param fleetEventListener the listener
     * @throws NullPointerException if {@code fleetEventListener} is {@code null}
     */
    public void unsubscribe(FleetEventListener fleetEventListener) {
        Objects.requireNonNull(fleetEventListener, "fleetEventListener");
        listeners.remove(fleetEventListener);
    }

    /**
     * Delivers an event to every subscribed listener, one after the other, on the calling thread.
     * Listeners that subscribe or unsubscribe during delivery only affect later events.
     *
     * @param fleetEvent the event
     * @throws NullPointerException if {@code fleetEvent} is {@code null}
     */
    public void publish(FleetEvent fleetEvent) {
        Objects.requireNonNull(fleetEvent, "fleetEvent");
        for (FleetEventListener listener : listeners) {
            try {
                listener.onEvent(fleetEvent);
            } catch (RuntimeException e) {
                LOGGER.log(Level.SEVERE, "A listener failed while handling " + fleetEvent, e);
            }
        }
    }
}
