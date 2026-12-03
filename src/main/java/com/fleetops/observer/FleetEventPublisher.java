package com.fleetops.observer;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Passes events from services to everything that has subscribed (Observer pattern, NFR-16). */
public class FleetEventPublisher {

    private static final Logger LOGGER = Logger.getLogger(FleetEventPublisher.class.getName());

    private final CopyOnWriteArrayList<FleetEventListener> listeners = new CopyOnWriteArrayList<>();

    /** Creates a publisher without listeners. */
    public FleetEventPublisher() {}

    /** Subscribes a listener to all following events. */
    public void subscribe(FleetEventListener fleetEventListener) {
        Objects.requireNonNull(fleetEventListener, "fleetEventListener");
        listeners.addIfAbsent(fleetEventListener);
    }

    /** Unsubscribes a listener, so it gets no more events. */
    public void unsubscribe(FleetEventListener fleetEventListener) {
        Objects.requireNonNull(fleetEventListener, "fleetEventListener");
        listeners.remove(fleetEventListener);
    }

    /** Delivers an event to every subscribed listener, one after the other, on the calling thread. */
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
