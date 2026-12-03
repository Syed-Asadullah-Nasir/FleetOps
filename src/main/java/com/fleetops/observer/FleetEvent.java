package com.fleetops.observer;

import java.time.LocalDateTime;
import java.util.Objects;

/** Something that happened in the fleet that the user interface should show (FR-43, NFR-02). */
public final class FleetEvent {

    private final FleetEventType type;
    private final Object payload;
    private final LocalDateTime timestamp;
    private final boolean external;

    /** Creates an internal event that happened now. */
    public FleetEvent(FleetEventType type, Object payload) {
        this(type, payload, false);
    }

    private FleetEvent(FleetEventType type, Object payload, boolean external) {
        this.type = Objects.requireNonNull(type, "type");
        this.payload = Objects.requireNonNull(payload, "payload");
        this.timestamp = LocalDateTime.now();
        this.external = external;
    }

    /** Creates an external event that happened now: a change made in another window, seen by the change poller. */
    public static FleetEvent external(FleetEventType type, Object payload) {
        return new FleetEvent(type, payload, true);
    }

    /** Returns the kind of event. */
    public FleetEventType getType() {
        return type;
    }

    /** Returns the object the event is about. */
    public Object getPayload() {
        return payload;
    }

    /** Returns when the event was created. */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    /** Tells whether the change was made in another window. */
    public boolean isExternal() {
        return external;
    }

    @Override
    public String toString() {
        return "FleetEvent[" + type + ", " + payload.getClass().getSimpleName() + (external ? ", external, " : ", ")
                + timestamp + "]";
    }
}
