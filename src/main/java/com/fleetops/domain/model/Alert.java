package com.fleetops.domain.model;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * An alert about a vessel, shown to dispatchers (FR-38 to FR-44, FR-81).
 */
public class Alert implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the alert is saved). */
    private int alertId;
    /** The kind of alert. */
    private AlertType type;
    /** The severity. */
    private AlertSeverity severity;
    /** The alert text. */
    private String message;
    /** The status. */
    private AlertStatus status = AlertStatus.OPEN;
    /** When the alert was raised. */
    private LocalDateTime createdAt;
    /** The user who last handled the alert, or null. */
    private User handledBy;
    /** When the alert was last handled, or null. */
    private LocalDateTime handledAt;
    /** The note given when the alert was resolved, or null. */
    private String resolutionNote;
    /** The optimistic-locking version. */
    private int version;
    /** The vessel the alert is about. */
    private Vessel vessel;
    /** The voyage the alert is about, or null. */
    private Voyage voyage;
    /** The restricted area the alert is about, or null. */
    private RestrictedArea restrictedArea;

    /**
     * Creates an empty Alert. Needed by Hibernate; use the other constructor in code.
     */
    public Alert() {
    }

    /**
     * Creates an open alert.
     *
     * @param type the kind of alert
     * @param severity the severity
     * @param message the alert text
     * @param vessel the vessel
     */
    public Alert(AlertType type, AlertSeverity severity, String message, Vessel vessel) {
        this.type = type;
        this.severity = severity;
        this.message = message;
        this.vessel = vessel;
        this.createdAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the alert is saved).
     *
     * @return the id (0 until the alert is saved)
     */
    public int getAlertId() {
        return alertId;
    }

    /**
     * Sets the id (0 until the alert is saved).
     *
     * @param alertId the id (0 until the alert is saved)
     */
    public void setAlertId(int alertId) {
        this.alertId = alertId;
    }

    /**
     * Returns the kind of alert.
     *
     * @return the kind of alert
     */
    public AlertType getType() {
        return type;
    }

    /**
     * Sets the kind of alert.
     *
     * @param type the kind of alert
     */
    public void setType(AlertType type) {
        this.type = type;
    }

    /**
     * Returns the severity.
     *
     * @return the severity
     */
    public AlertSeverity getSeverity() {
        return severity;
    }

    /**
     * Sets the severity.
     *
     * @param severity the severity
     */
    public void setSeverity(AlertSeverity severity) {
        this.severity = severity;
    }

    /**
     * Returns the alert text.
     *
     * @return the alert text
     */
    public String getMessage() {
        return message;
    }

    /**
     * Sets the alert text.
     *
     * @param message the alert text
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * Returns the status.
     *
     * @return the status
     */
    public AlertStatus getStatus() {
        return status;
    }

    /**
     * Sets the status.
     *
     * @param status the status
     */
    public void setStatus(AlertStatus status) {
        this.status = status;
    }

    /**
     * Returns when the alert was raised.
     *
     * @return when the alert was raised
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Sets when the alert was raised.
     *
     * @param createdAt when the alert was raised
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * Returns the user who last handled the alert, or null.
     *
     * @return the user who last handled the alert, or null
     */
    public User getHandledBy() {
        return handledBy;
    }

    /**
     * Sets the user who last handled the alert, or null.
     *
     * @param handledBy the user who last handled the alert, or null
     */
    public void setHandledBy(User handledBy) {
        this.handledBy = handledBy;
    }

    /**
     * Returns when the alert was last handled, or null.
     *
     * @return when the alert was last handled, or null
     */
    public LocalDateTime getHandledAt() {
        return handledAt;
    }

    /**
     * Sets when the alert was last handled, or null.
     *
     * @param handledAt when the alert was last handled, or null
     */
    public void setHandledAt(LocalDateTime handledAt) {
        this.handledAt = handledAt;
    }

    /**
     * Returns the note given when the alert was resolved, or null.
     *
     * @return the note given when the alert was resolved, or null
     */
    public String getResolutionNote() {
        return resolutionNote;
    }

    /**
     * Sets the note given when the alert was resolved, or null.
     *
     * @param resolutionNote the note given when the alert was resolved, or null
     */
    public void setResolutionNote(String resolutionNote) {
        this.resolutionNote = resolutionNote;
    }

    /**
     * Returns the optimistic-locking version.
     *
     * @return the optimistic-locking version
     */
    public int getVersion() {
        return version;
    }

    /**
     * Sets the optimistic-locking version.
     *
     * @param version the optimistic-locking version
     */
    public void setVersion(int version) {
        this.version = version;
    }

    /**
     * Returns the vessel the alert is about.
     *
     * @return the vessel the alert is about
     */
    public Vessel getVessel() {
        return vessel;
    }

    /**
     * Sets the vessel the alert is about.
     *
     * @param vessel the vessel the alert is about
     */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /**
     * Returns the voyage the alert is about, or null.
     *
     * @return the voyage the alert is about, or null
     */
    public Voyage getVoyage() {
        return voyage;
    }

    /**
     * Sets the voyage the alert is about, or null.
     *
     * @param voyage the voyage the alert is about, or null
     */
    public void setVoyage(Voyage voyage) {
        this.voyage = voyage;
    }

    /**
     * Returns the restricted area the alert is about, or null.
     *
     * @return the restricted area the alert is about, or null
     */
    public RestrictedArea getRestrictedArea() {
        return restrictedArea;
    }

    /**
     * Sets the restricted area the alert is about, or null.
     *
     * @param restrictedArea the restricted area the alert is about, or null
     */
    public void setRestrictedArea(RestrictedArea restrictedArea) {
        this.restrictedArea = restrictedArea;
    }

    /**
     * Acknowledges an open alert and records who did it and when (FR-42).
     *
     * @param user the user who acknowledges the alert
     * @throws IllegalStateException if the alert is not open
     */
    public void acknowledge(User user) {
        Objects.requireNonNull(user, "user");
        if (status != AlertStatus.OPEN) {
            throw new IllegalStateException("Only an open alert can be acknowledged but it is " + status);
        }
        this.status = AlertStatus.ACKNOWLEDGED;
        this.handledBy = user;
        this.handledAt = LocalDateTime.now();
    }

    /**
     * Resolves an alert and records the note, who did it and when (FR-42). The system resolves
     * an alert automatically with the note "auto-resolved" when its condition no longer holds
     * (FR-81); in that case {@code user} is {@code null} and an earlier handler is kept.
     *
     * @param user the user who resolves the alert, or {@code null} when the system does it
     * @param note an optional comment
     * @throws IllegalStateException if the alert is already resolved
     */
    public void resolve(User user, String note) {
        if (status == AlertStatus.RESOLVED) {
            throw new IllegalStateException("The alert is already resolved");
        }
        this.status = AlertStatus.RESOLVED;
        this.resolutionNote = note;
        if (user != null) {
            this.handledBy = user;
        }
        this.handledAt = LocalDateTime.now();
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved Alert objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Alert other)) {
            return false;
        }
        return alertId != 0 && alertId == other.alertId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return Alert.class.getSimpleName().hashCode();
    }
}
