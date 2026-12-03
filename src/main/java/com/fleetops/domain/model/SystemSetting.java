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

/** One named system setting, for example the default fuel burn rate or the minimum fuel reserve (FR-33). */
@Entity
@Table(name = "system_settings")
public class SystemSetting implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "setting_id")
    private int settingId;

    @Column(name = "setting_key", nullable = false, length = 60, unique = true)
    private String key;

    @Column(name = "setting_value", nullable = false, length = 255)
    private String value;

    @ManyToOne(optional = false)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** Creates an empty SystemSetting. */
    public SystemSetting() {
    }

    /** Creates a setting changed now. */
    public SystemSetting(String key, String value, User updatedBy) {
        this.key = key;
        this.value = value;
        this.updatedBy = updatedBy;
        this.updatedAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the setting is saved). */
    public int getSettingId() {
        return settingId;
    }

    /** Sets the id (0 until the setting is saved). */
    public void setSettingId(int settingId) {
        this.settingId = settingId;
    }

    /** Returns the setting name. */
    public String getKey() {
        return key;
    }

    /** Sets the setting name. */
    public void setKey(String key) {
        this.key = key;
    }

    /** Returns the setting value. */
    public String getValue() {
        return value;
    }

    /** Sets the setting value. */
    public void setValue(String value) {
        this.value = value;
    }

    /** Returns the administrator who last changed the setting. */
    public User getUpdatedBy() {
        return updatedBy;
    }

    /** Sets the administrator who last changed the setting. */
    public void setUpdatedBy(User updatedBy) {
        this.updatedBy = updatedBy;
    }

    /** Returns when the setting was last changed. */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /** Sets when the setting was last changed. */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SystemSetting other)) {
            return false;
        }
        return settingId != 0 && settingId == other.getSettingId();
    }

    @Override
    public int hashCode() {
        return SystemSetting.class.getSimpleName().hashCode();
    }
}
