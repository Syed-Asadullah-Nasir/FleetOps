package com.fleetops.domain.model;

import com.fleetops.domain.enums.VoyageEventType;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * One entry in the history of a voyage: who did what and when (FR-29, FR-31).
 */
public class VoyageEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private int eventId;
    private Voyage voyage;
    private User performedBy;
    private VoyageEventType eventType;
    private String note;
    private LocalDateTime eventTime;

    /**
     * Creates an empty VoyageEvent. Needed by Hibernate; use the other constructor in code.
     */
    public VoyageEvent() {
    }

    /**
     * Creates an event that happened now.
     *
     * @param voyage the voyage
     * @param performedBy the user
     * @param eventType the kind of event
     * @param note an optional note, or null
     */
    public VoyageEvent(Voyage voyage, User performedBy, VoyageEventType eventType, String note) {
        this.voyage = voyage;
        this.performedBy = performedBy;
        this.eventType = eventType;
        this.note = note;
        this.eventTime = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the event is saved).
     *
     * @return the id (0 until the event is saved)
     */
    public int getEventId() {
        return eventId;
    }

    /**
     * Sets the id (0 until the event is saved).
     *
     * @param eventId the id (0 until the event is saved)
     */
    public void setEventId(int eventId) {
        this.eventId = eventId;
    }

    /**
     * Returns the voyage the event belongs to.
     *
     * @return the voyage the event belongs to
     */
    public Voyage getVoyage() {
        return voyage;
    }

    /**
     * Sets the voyage the event belongs to.
     *
     * @param voyage the voyage the event belongs to
     */
    public void setVoyage(Voyage voyage) {
        this.voyage = voyage;
    }

    /**
     * Returns the user who caused the event.
     *
     * @return the user who caused the event
     */
    public User getPerformedBy() {
        return performedBy;
    }

    /**
     * Sets the user who caused the event.
     *
     * @param performedBy the user who caused the event
     */
    public void setPerformedBy(User performedBy) {
        this.performedBy = performedBy;
    }

    /**
     * Returns the kind of event.
     *
     * @return the kind of event
     */
    public VoyageEventType getEventType() {
        return eventType;
    }

    /**
     * Sets the kind of event.
     *
     * @param eventType the kind of event
     */
    public void setEventType(VoyageEventType eventType) {
        this.eventType = eventType;
    }

    /**
     * Returns an optional note, or null.
     *
     * @return an optional note, or null
     */
    public String getNote() {
        return note;
    }

    /**
     * Sets an optional note, or null.
     *
     * @param note an optional note, or null
     */
    public void setNote(String note) {
        this.note = note;
    }

    /**
     * Returns when the event happened.
     *
     * @return when the event happened
     */
    public LocalDateTime getEventTime() {
        return eventTime;
    }

    /**
     * Sets when the event happened.
     *
     * @param eventTime when the event happened
     */
    public void setEventTime(LocalDateTime eventTime) {
        this.eventTime = eventTime;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved VoyageEvent objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof VoyageEvent other)) {
            return false;
        }
        return eventId != 0 && eventId == other.eventId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return VoyageEvent.class.getSimpleName().hashCode();
    }
}
