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

/** One entry in the history of a voyage: who did what and when (FR-29, FR-31). */
@Entity
@Table(name = "voyage_events")
public class VoyageEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private int eventId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "voyage_id", nullable = false)
    private Voyage voyage;

    @ManyToOne(optional = false)
    @JoinColumn(name = "performed_by", nullable = false)
    private User performedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false)
    private VoyageEventType eventType;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "event_time", nullable = false)
    private LocalDateTime eventTime;

    /** Creates an empty VoyageEvent. */
    public VoyageEvent() {
    }

    /** Creates an event that happened now. */
    public VoyageEvent(Voyage voyage, User performedBy, VoyageEventType eventType, String note) {
        this.voyage = voyage;
        this.performedBy = performedBy;
        this.eventType = eventType;
        this.note = note;
        this.eventTime = LocalDateTime.now();
    }

    /** Returns the id (0 until the event is saved). */
    public int getEventId() {
        return eventId;
    }

    /** Sets the id (0 until the event is saved). */
    public void setEventId(int eventId) {
        this.eventId = eventId;
    }

    /** Returns the voyage the event belongs to. */
    public Voyage getVoyage() {
        return voyage;
    }

    /** Sets the voyage the event belongs to. */
    public void setVoyage(Voyage voyage) {
        this.voyage = voyage;
    }

    /** Returns the user who caused the event. */
    public User getPerformedBy() {
        return performedBy;
    }

    /** Sets the user who caused the event. */
    public void setPerformedBy(User performedBy) {
        this.performedBy = performedBy;
    }

    /** Returns the kind of event. */
    public VoyageEventType getEventType() {
        return eventType;
    }

    /** Sets the kind of event. */
    public void setEventType(VoyageEventType eventType) {
        this.eventType = eventType;
    }

    /** Returns an optional note, or null. */
    public String getNote() {
        return note;
    }

    /** Sets an optional note, or null. */
    public void setNote(String note) {
        this.note = note;
    }

    /** Returns when the event happened. */
    public LocalDateTime getEventTime() {
        return eventTime;
    }

    /** Sets when the event happened. */
    public void setEventTime(LocalDateTime eventTime) {
        this.eventTime = eventTime;
    }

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

    @Override
    public int hashCode() {
        return VoyageEvent.class.getSimpleName().hashCode();
    }
}
