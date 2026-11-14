package com.fleetops.domain.model;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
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

/**
 * Configuration of one alert type: on or off, threshold and severity (FR-40).
 */
@Entity
@Table(name = "alert_rules")
public class AlertRule implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the rule is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rule_id")
    private int ruleId;

    /** The alert type the rule configures. */
    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", nullable = false, unique = true)
    private AlertType alertType;

    /** The threshold (for example an approach distance), or null if the type has none. */
    @Column(name = "threshold_value")
    private Double threshold;

    /** Whether alerts of this type are created. */
    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** The severity given to alerts of this type. */
    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private AlertSeverity severity;

    /** The administrator who last changed the rule. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    /**
     * Creates an empty AlertRule. Needed by Hibernate; use the other constructor in code.
     */
    public AlertRule() {
    }

    /**
     * Creates a rule.
     *
     * @param alertType the alert type
     * @param threshold the threshold, or null
     * @param enabled whether the type is enabled
     * @param severity the severity
     * @param updatedBy the administrator
     */
    public AlertRule(AlertType alertType, Double threshold, boolean enabled, AlertSeverity severity, User updatedBy) {
        this.alertType = alertType;
        this.threshold = threshold;
        this.enabled = enabled;
        this.severity = severity;
        this.updatedBy = updatedBy;
    }

    /**
     * Returns the id (0 until the rule is saved).
     *
     * @return the id (0 until the rule is saved)
     */
    public int getRuleId() {
        return ruleId;
    }

    /**
     * Sets the id (0 until the rule is saved).
     *
     * @param ruleId the id (0 until the rule is saved)
     */
    public void setRuleId(int ruleId) {
        this.ruleId = ruleId;
    }

    /**
     * Returns the alert type the rule configures.
     *
     * @return the alert type the rule configures
     */
    public AlertType getAlertType() {
        return alertType;
    }

    /**
     * Sets the alert type the rule configures.
     *
     * @param alertType the alert type the rule configures
     */
    public void setAlertType(AlertType alertType) {
        this.alertType = alertType;
    }

    /**
     * Returns the threshold (for example an approach distance), or null if the type has none.
     *
     * @return the threshold (for example an approach distance), or null if the type has none
     */
    public Double getThreshold() {
        return threshold;
    }

    /**
     * Sets the threshold (for example an approach distance), or null if the type has none.
     *
     * @param threshold the threshold (for example an approach distance), or null if the type has none
     */
    public void setThreshold(Double threshold) {
        this.threshold = threshold;
    }

    /**
     * Returns whether alerts of this type are created.
     *
     * @return whether alerts of this type are created
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sets whether alerts of this type are created.
     *
     * @param enabled whether alerts of this type are created
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Returns the severity given to alerts of this type.
     *
     * @return the severity given to alerts of this type
     */
    public AlertSeverity getSeverity() {
        return severity;
    }

    /**
     * Sets the severity given to alerts of this type.
     *
     * @param severity the severity given to alerts of this type
     */
    public void setSeverity(AlertSeverity severity) {
        this.severity = severity;
    }

    /**
     * Returns the administrator who last changed the rule.
     *
     * @return the administrator who last changed the rule
     */
    public User getUpdatedBy() {
        return updatedBy;
    }

    /**
     * Sets the administrator who last changed the rule.
     *
     * @param updatedBy the administrator who last changed the rule
     */
    public void setUpdatedBy(User updatedBy) {
        this.updatedBy = updatedBy;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved AlertRule objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AlertRule other)) {
            return false;
        }
        return ruleId != 0 && ruleId == other.getRuleId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return AlertRule.class.getSimpleName().hashCode();
    }
}
