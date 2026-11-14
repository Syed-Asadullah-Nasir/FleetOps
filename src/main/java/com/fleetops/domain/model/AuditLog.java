package com.fleetops.domain.model;

import com.fleetops.domain.enums.AuditEntityType;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * One entry of the audit log: who changed what and when (NFR-13).
 */
public class AuditLog implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the entry is saved). */
    private int auditId;
    /** The user who made the change. */
    private User user;
    /** The kind of record that changed. */
    private AuditEntityType entityType;
    /** The id of the record that changed. */
    private int entityId;
    /** What was done. */
    private String action;
    /** The value before the change, or null. */
    private String oldValue;
    /** The value after the change, or null. */
    private String newValue;
    /** When the change was made. */
    private LocalDateTime loggedAt;

    /**
     * Creates an empty AuditLog. Needed by Hibernate; use the other constructor in code.
     */
    public AuditLog() {
    }

    /**
     * Creates an entry logged now.
     *
     * @param user the user
     * @param entityType the kind of record
     * @param entityId the record id
     * @param action what was done
     * @param oldValue the old value, or null
     * @param newValue the new value, or null
     */
    public AuditLog(User user, AuditEntityType entityType, int entityId, String action, String oldValue, String newValue) {
        this.user = user;
        this.entityType = entityType;
        this.entityId = entityId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.loggedAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the entry is saved).
     *
     * @return the id (0 until the entry is saved)
     */
    public int getAuditId() {
        return auditId;
    }

    /**
     * Sets the id (0 until the entry is saved).
     *
     * @param auditId the id (0 until the entry is saved)
     */
    public void setAuditId(int auditId) {
        this.auditId = auditId;
    }

    /**
     * Returns the user who made the change.
     *
     * @return the user who made the change
     */
    public User getUser() {
        return user;
    }

    /**
     * Sets the user who made the change.
     *
     * @param user the user who made the change
     */
    public void setUser(User user) {
        this.user = user;
    }

    /**
     * Returns the kind of record that changed.
     *
     * @return the kind of record that changed
     */
    public AuditEntityType getEntityType() {
        return entityType;
    }

    /**
     * Sets the kind of record that changed.
     *
     * @param entityType the kind of record that changed
     */
    public void setEntityType(AuditEntityType entityType) {
        this.entityType = entityType;
    }

    /**
     * Returns the id of the record that changed.
     *
     * @return the id of the record that changed
     */
    public int getEntityId() {
        return entityId;
    }

    /**
     * Sets the id of the record that changed.
     *
     * @param entityId the id of the record that changed
     */
    public void setEntityId(int entityId) {
        this.entityId = entityId;
    }

    /**
     * Returns what was done.
     *
     * @return what was done
     */
    public String getAction() {
        return action;
    }

    /**
     * Sets what was done.
     *
     * @param action what was done
     */
    public void setAction(String action) {
        this.action = action;
    }

    /**
     * Returns the value before the change, or null.
     *
     * @return the value before the change, or null
     */
    public String getOldValue() {
        return oldValue;
    }

    /**
     * Sets the value before the change, or null.
     *
     * @param oldValue the value before the change, or null
     */
    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    /**
     * Returns the value after the change, or null.
     *
     * @return the value after the change, or null
     */
    public String getNewValue() {
        return newValue;
    }

    /**
     * Sets the value after the change, or null.
     *
     * @param newValue the value after the change, or null
     */
    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }

    /**
     * Returns when the change was made.
     *
     * @return when the change was made
     */
    public LocalDateTime getLoggedAt() {
        return loggedAt;
    }

    /**
     * Sets when the change was made.
     *
     * @param loggedAt when the change was made
     */
    public void setLoggedAt(LocalDateTime loggedAt) {
        this.loggedAt = loggedAt;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved AuditLog objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AuditLog other)) {
            return false;
        }
        return auditId != 0 && auditId == other.auditId;
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return AuditLog.class.getSimpleName().hashCode();
    }
}
