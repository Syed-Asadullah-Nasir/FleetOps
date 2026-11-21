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
 *
 * <p>An event is either <em>internal</em>, published by a service of this application after it saved a
 * change, or <em>external</em>, published by the change poller after it noticed in the database that
 * another window changed something. Screens treat both alike and reload. Services must ignore external
 * events: the window that made the change has already done the follow-up work (conflict checks,
 * recalculations, audit entries), and doing it again would repeat it.
 */
public final class FleetEvent {

    private final FleetEventType type;
    private final Object payload;
    private final LocalDateTime timestamp;
    private final boolean external;

    /**
     * Creates an internal event that happened now.
     *
     * @param type what kind of event it is
     * @param payload the object the event is about, as described by {@code type}
     * @throws NullPointerException if {@code type} or {@code payload} is {@code null}
     */
    public FleetEvent(FleetEventType type, Object payload) {
        this(type, payload, false);
    }

    private FleetEvent(FleetEventType type, Object payload, boolean external) {
        this.type = Objects.requireNonNull(type, "type");
        this.payload = Objects.requireNonNull(payload, "payload");
        this.timestamp = LocalDateTime.now();
        this.external = external;
    }

    /**
     * Creates an external event that happened now: a change made in another window, seen by the change
     * poller. Services ignore such events; screens reload as for any event.
     *
     * @param type what kind of event it is
     * @param payload the object the event is about; for polled events it is a {@link ChangeNotice}, except for
     *        {@link FleetEventType#CHAT_MESSAGE}, which carries the new {@code ChatMessage}
     * @return the event
     * @throws NullPointerException if {@code type} or {@code payload} is {@code null}
     */
    public static FleetEvent external(FleetEventType type, Object payload) {
        return new FleetEvent(type, payload, true);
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
     * Tells whether the event reports a change made in another window (seen by the change poller) instead of
     * one made by this application. Services must not act on such events.
     *
     * @return {@code true} for a polled event
     */
    public boolean isExternal() {
        return external;
    }

    /**
     * Describes the event for logs: the type and the class of the payload, but not the payload
     * itself, so no personal or sensitive data ends up in a log file.
     *
     * @return a short text
     */
    @Override
    public String toString() {
        return "FleetEvent[" + type + ", " + payload.getClass().getSimpleName() + (external ? ", external, " : ", ")
                + timestamp + "]";
    }
}
