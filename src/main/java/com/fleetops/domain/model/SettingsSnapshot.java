package com.fleetops.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/** A saved copy of the system settings that an Administrator can restore later (FR-63 to FR-65, FR-89). */
@Entity
@Table(name = "settings_snapshots")
public class SettingsSnapshot implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "snapshot_id")
    private int snapshotId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @ManyToOne(optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "payload", nullable = false)
    private byte[] payload = null;

    /** Creates an empty SettingsSnapshot. */
    public SettingsSnapshot() {
    }

    /** Creates a snapshot made now. */
    public SettingsSnapshot(String name, User createdBy, byte[] payload) {
        this.name = name;
        this.createdBy = createdBy;
        this.payload = payload == null ? null : payload.clone();
        this.createdAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the snapshot is saved). */
    public int getSnapshotId() {
        return snapshotId;
    }

    /** Sets the id (0 until the snapshot is saved). */
    public void setSnapshotId(int snapshotId) {
        this.snapshotId = snapshotId;
    }

    /** Returns the snapshot name. */
    public String getName() {
        return name;
    }

    /** Sets the snapshot name. */
    public void setName(String name) {
        this.name = name;
    }

    /** Returns the administrator who created the snapshot. */
    public User getCreatedBy() {
        return createdBy;
    }

    /** Sets the administrator who created the snapshot. */
    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
    }

    /** Returns when the snapshot was created. */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Sets when the snapshot was created. */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** Returns the serialized settings data. */
    public byte[] getPayload() {
        return payload == null ? null : payload.clone();
    }

    /** Sets the serialized settings data. */
    public void setPayload(byte[] payload) {
        this.payload = payload == null ? null : payload.clone();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SettingsSnapshot other)) {
            return false;
        }
        return snapshotId != 0 && snapshotId == other.getSnapshotId();
    }

    @Override
    public int hashCode() {
        return SettingsSnapshot.class.getSimpleName().hashCode();
    }
}
