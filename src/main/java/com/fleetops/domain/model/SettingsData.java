package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Content of a settings snapshot: system settings and alert rules (FR-63). */
public class SettingsData implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String name;
    private final LocalDateTime createdAt;
    private final LinkedHashMap<String, String> settings;
    private final ArrayList<RuleEntry> rules;

    /** Creates the content of a snapshot. */
    public SettingsData(String name, LocalDateTime createdAt, Map<String, String> settings, List<RuleEntry> rules) {
        this.name = name;
        this.createdAt = createdAt;
        this.settings = new LinkedHashMap<>(settings);
        this.rules = new ArrayList<>(rules);
    }

    /** Returns the snapshot name. */
    public String getName() {
        return name;
    }

    /** Returns when the snapshot was made. */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** Returns the settings. */
    public Map<String, String> getSettings() {
        return Collections.unmodifiableMap(settings);
    }

    /** Returns the alert rules. */
    public List<RuleEntry> getRules() {
        return Collections.unmodifiableList(rules);
    }

    /** One alert rule of a snapshot. */
    public static class RuleEntry implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private final String alertType;
        private final boolean enabled;
        private final String severity;
        private final Double threshold;

        /** Creates a rule entry. */
        public RuleEntry(String alertType, boolean enabled, String severity, Double threshold) {
            this.alertType = alertType;
            this.enabled = enabled;
            this.severity = severity;
            this.threshold = threshold;
        }

        /** Returns the name of the alert type. */
        public String getAlertType() {
            return alertType;
        }

        /** Tells whether alerts of the type are raised. */
        public boolean isEnabled() {
            return enabled;
        }

        /** Returns the name of the severity. */
        public String getSeverity() {
            return severity;
        }

        /** Returns the threshold. */
        public Double getThreshold() {
            return threshold;
        }
    }
}
