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

/**
 * One named system setting, for example the default fuel burn rate or the minimum fuel reserve (FR-33).
 */
@Entity
@Table(name = "system_settings")
public class SystemSetting implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the setting is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "setting_id")
    private int settingId;

    /** The setting name. */
    @Column(name = "setting_key", nullable = false, length = 60, unique = true)
    private String key;

    /** The setting value. */
    @Column(name = "setting_value", nullable = false, length = 255)
    private String value;

    /** The administrator who last changed the setting. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    /** When the setting was last changed. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * Creates an empty SystemSetting. Needed by Hibernate; use the other constructor in code.
     */
    public SystemSetting() {
    }

    /**
     * Creates a setting changed now.
     *
     * @param key the setting name
     * @param value the setting value
     * @param updatedBy the administrator
     */
    public SystemSetting(String key, String value, User updatedBy) {
        this.key = key;
        this.value = value;
        this.updatedBy = updatedBy;
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the setting is saved).
     *
     * @return the id (0 until the setting is saved)
     */
    public int getSettingId() {
        return settingId;
    }

    /**
     * Sets the id (0 until the setting is saved).
     *
     * @param settingId the id (0 until the setting is saved)
     */
    public void setSettingId(int settingId) {
        this.settingId = settingId;
    }

    /**
     * Returns the setting name.
     *
     * @return the setting name
     */
    public String getKey() {
        return key;
    }

    /**
     * Sets the setting name.
     *
     * @param key the setting name
     */
    public void setKey(String key) {
        this.key = key;
    }

    /**
     * Returns the setting value.
     *
     * @return the setting value
     */
    public String getValue() {
        return value;
    }

    /**
     * Sets the setting value.
     *
     * @param value the setting value
     */
    public void setValue(String value) {
        this.value = value;
    }

    /**
     * Returns the administrator who last changed the setting.
     *
     * @return the administrator who last changed the setting
     */
    public User getUpdatedBy() {
        return updatedBy;
    }

    /**
     * Sets the administrator who last changed the setting.
     *
     * @param updatedBy the administrator who last changed the setting
     */
    public void setUpdatedBy(User updatedBy) {
        this.updatedBy = updatedBy;
    }

    /**
     * Returns when the setting was last changed.
     *
     * @return when the setting was last changed
     */
    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    /**
     * Sets when the setting was last changed.
     *
     * @param updatedAt when the setting was last changed
     */
    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved SystemSetting objects with the same id
     */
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

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return SystemSetting.class.getSimpleName().hashCode();
    }
}
