package com.fleetops.domain.model;

import com.fleetops.domain.enums.VoyageEventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * One entry in the history of a voyage: who did what and when (FR-29, FR-31).
 */
@Entity
@Table(name = "voyage_events")
public class VoyageEvent implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the event is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private int eventId;

    /** The voyage the event belongs to. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "voyage_id", nullable = false)
    private Voyage voyage;

    /** The user who caused the event. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "performed_by", nullable = false)
    private User performedBy;

    /** The kind of event. */
    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private VoyageEventType eventType;

    /** An optional note, or null. */
    @Column(name = "note", length = 255)
    private String note;

    /** When the event happened. */
    @Column(name = "event_time", nullable = false)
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
        return eventId != 0 && eventId == other.getEventId();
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
