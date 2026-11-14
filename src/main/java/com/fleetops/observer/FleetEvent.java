package com.fleetops.observer;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Something that happened in the fleet and that the user interface should show, for example a new
 * alert or a vessel that moved (FR-43, NFR-02).
 *
 * <p>An event never changes after it is created, so it can be passed to several listeners on
 * different threads. The payload is the object described by the {@link FleetEventType}; listeners
 * must treat it as read-only.
 */
public final class FleetEvent {

    private final FleetEventType type;
    private final Object payload;
    private final LocalDateTime timestamp;

    /**
     * Creates an event that happened now.
     *
     * @param type what kind of event it is
     * @param payload the object the event is about, as described by {@code type}
     * @throws NullPointerException if {@code type} or {@code payload} is {@code null}
     */
    public FleetEvent(FleetEventType type, Object payload) {
        this.type = Objects.requireNonNull(type, "type");
        this.payload = Objects.requireNonNull(payload, "payload");
        this.timestamp = LocalDateTime.now();
    }

    /**
     * Returns the kind of event.
     *
     * @return the event type
     */
    public FleetEventType getType() {
        return type;
    }

    /**
     * Returns the object the event is about.
     *
     * @return the payload, never {@code null}
     */
    public Object getPayload() {
        return payload;
    }

    /**
     * Returns when the event was created.
     *
     * @return the creation time
     */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    /**
     * Describes the event for logs: the type and the class of the payload, but not the payload
     * itself, so no personal or sensitive data ends up in a log file.
     *
     * @return a short text
     */
    @Override
    public String toString() {
        return "FleetEvent[" + type + ", " + payload.getClass().getSimpleName() + ", " + timestamp + "]";
    }
}
