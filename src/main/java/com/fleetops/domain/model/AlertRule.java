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

/** Configuration of one alert type: on or off, threshold and severity (FR-40). */
@Entity
@Table(name = "alert_rules")
public class AlertRule implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rule_id")
    private int ruleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", nullable = false, unique = true)
    private AlertType alertType;

    @Column(name = "threshold_value")
    private Double threshold;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private AlertSeverity severity;

    @ManyToOne(optional = false)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    /** Creates an empty AlertRule. */
    public AlertRule() {
    }

    /** Creates a rule. */
    public AlertRule(AlertType alertType, Double threshold, boolean enabled, AlertSeverity severity, User updatedBy) {
        this.alertType = alertType;
        this.threshold = threshold;
        this.enabled = enabled;
        this.severity = severity;
        this.updatedBy = updatedBy;
    }

    /** Returns the id (0 until the rule is saved). */
    public int getRuleId() {
        return ruleId;
    }

    /** Sets the id (0 until the rule is saved). */
    public void setRuleId(int ruleId) {
        this.ruleId = ruleId;
    }

    /** Returns the alert type the rule configures. */
    public AlertType getAlertType() {
        return alertType;
    }

    /** Sets the alert type the rule configures. */
    public void setAlertType(AlertType alertType) {
        this.alertType = alertType;
    }

    /** Returns the threshold (for example an approach distance), or null if the type has none. */
    public Double getThreshold() {
        return threshold;
    }

    /** Sets the threshold (for example an approach distance), or null if the type has none. */
    public void setThreshold(Double threshold) {
        this.threshold = threshold;
    }

    /** Returns whether alerts of this type are created. */
    public boolean isEnabled() {
        return enabled;
    }

    /** Sets whether alerts of this type are created. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Returns the severity given to alerts of this type. */
    public AlertSeverity getSeverity() {
        return severity;
    }

    /** Sets the severity given to alerts of this type. */
    public void setSeverity(AlertSeverity severity) {
        this.severity = severity;
    }

    /** Returns the administrator who last changed the rule. */
    public User getUpdatedBy() {
        return updatedBy;
    }

    /** Sets the administrator who last changed the rule. */
    public void setUpdatedBy(User updatedBy) {
        this.updatedBy = updatedBy;
    }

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

    @Override
    public int hashCode() {
        return AlertRule.class.getSimpleName().hashCode();
    }
}
