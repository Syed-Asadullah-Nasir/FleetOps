package com.fleetops.domain.model;

import com.fleetops.domain.enums.AuditEntityType;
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

/** One entry of the audit log: who changed what and when (NFR-13). */
@Entity
@Table(name = "audit_log")
public class AuditLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private int auditId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private AuditEntityType entityType;

    @Column(name = "entity_id", nullable = false)
    private int entityId;

    @Column(name = "action", nullable = false, length = 40)
    private String action;

    @Column(name = "old_value", length = 60)
    private String oldValue;

    @Column(name = "new_value", length = 60)
    private String newValue;

    @Column(name = "logged_at", nullable = false)
    private LocalDateTime loggedAt;

    /** Creates an empty AuditLog. */
    public AuditLog() {
    }

    /** Creates an entry logged now. */
    public AuditLog(User user, AuditEntityType entityType, int entityId, String action, String oldValue, String newValue) {
        this.user = user;
        this.entityType = entityType;
        this.entityId = entityId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.loggedAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the entry is saved). */
    public int getAuditId() {
        return auditId;
    }

    /** Sets the id (0 until the entry is saved). */
    public void setAuditId(int auditId) {
        this.auditId = auditId;
    }

    /** Returns the user who made the change. */
    public User getUser() {
        return user;
    }

    /** Sets the user who made the change. */
    public void setUser(User user) {
        this.user = user;
    }

    /** Returns the kind of record that changed. */
    public AuditEntityType getEntityType() {
        return entityType;
    }

    /** Sets the kind of record that changed. */
    public void setEntityType(AuditEntityType entityType) {
        this.entityType = entityType;
    }

    /** Returns the id of the record that changed. */
    public int getEntityId() {
        return entityId;
    }

    /** Sets the id of the record that changed. */
    public void setEntityId(int entityId) {
        this.entityId = entityId;
    }

    /** Returns what was done. */
    public String getAction() {
        return action;
    }

    /** Sets what was done. */
    public void setAction(String action) {
        this.action = action;
    }

    /** Returns the value before the change, or null. */
    public String getOldValue() {
        return oldValue;
    }

    /** Sets the value before the change, or null. */
    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    /** Returns the value after the change, or null. */
    public String getNewValue() {
        return newValue;
    }

    /** Sets the value after the change, or null. */
    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }

    /** Returns when the change was made. */
    public LocalDateTime getLoggedAt() {
        return loggedAt;
    }

    /** Sets when the change was made. */
    public void setLoggedAt(LocalDateTime loggedAt) {
        this.loggedAt = loggedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AuditLog other)) {
            return false;
        }
        return auditId != 0 && auditId == other.getAuditId();
    }

    @Override
    public int hashCode() {
        return AuditLog.class.getSimpleName().hashCode();
    }
}
