package com.fleetops.observer;

/**
 * The kinds of events that services announce to the user interface (FR-43, NFR-02).
 *
 * <p>Each constant says which object the event carries as its payload, so a listener knows what to
 * cast it to. That holds for events published by the services. An event that the change poller publishes
 * after it saw a change made in another window (see {@link FleetEvent#isExternal()}) carries a
 * {@link ChangeNotice} instead, except {@link #CHAT_MESSAGE}, which still carries the {@code ChatMessage}.
 */
public enum FleetEventType {

    /** A new alert was raised or an alert changed; the payload is the {@code Alert}. */
    ALERT_RAISED,

    /** A vessel moved or its fuel or status changed; the payload is the {@code Vessel}. */
    VESSEL_MOVED,

    /** A voyage, its route or its status changed; the payload is the {@code Voyage}. */
    VOYAGE_CHANGED,

    /**
     * An operator reported a new incident or help request, or a Dispatcher answered or changed one. The
     * payload is the {@code Incident} or the {@code AssistanceRequest} concerned, so a listener checks
     * which of the two it received.
     */
    INCIDENT_REPORTED,

    /** A new chat message was sent; the payload is the {@code ChatMessage}. */
    CHAT_MESSAGE,

    /** A restricted area was created, changed, activated, deactivated or deleted; the payload is the {@code RestrictedArea}. */
    ZONE_CHANGED,

    /** A port was moved by the Administrator (approved extension "Edit ports"); the payload is the {@code Port}. */
    PORT_CHANGED
}
