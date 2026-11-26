package com.fleetops.domain.model;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The content of a settings snapshot: the system settings (system limits and fuel settings) and the alert
 * rules (FR-63). An object of this class is what is turned into bytes with Java serialization, stored in
 * {@code settings_snapshots.payload} and written to an export file.
 *
 * <p>{@code serialVersionUID} is fixed, so a file written by an incompatible version of this class is
 * detected when it is read (NFR-24, FR-65). The class is a normal class, not a record, because the
 * version check does not apply to records. Alert types and severities are kept as text, so that a file
 * with a name that does not exist is rejected by the settings check (FR-89) and not by the reader.
 */
public class SettingsData implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The snapshot name. */
    private final String name;
    /** When the snapshot was made. */
    private final LocalDateTime createdAt;
    /** The system settings, name to value, in a stable order. */
    private final LinkedHashMap<String, String> settings;
    /** The alert rules, one per alert type. */
    private final ArrayList<RuleEntry> rules;

    /**
     * Creates the content of a snapshot.
     *
     * @param name the snapshot name
     * @param createdAt when the snapshot was made
     * @param settings the settings, name to value
     * @param rules the alert rules
     */
    public SettingsData(String name, LocalDateTime createdAt, Map<String, String> settings, List<RuleEntry> rules) {
        this.name = name;
        this.createdAt = createdAt;
        this.settings = new LinkedHashMap<>(settings);
        this.rules = new ArrayList<>(rules);
    }

    /**
     * Returns the snapshot name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns when the snapshot was made.
     *
     * @return the time
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Returns the settings.
     *
     * @return an unmodifiable map from setting name to value
     */
    public Map<String, String> getSettings() {
        return Collections.unmodifiableMap(settings);
    }

    /**
     * Returns the alert rules.
     *
     * @return an unmodifiable list, possibly empty
     */
    public List<RuleEntry> getRules() {
        return Collections.unmodifiableList(rules);
    }

    /**
     * One alert rule of a snapshot. It has its own fixed {@code serialVersionUID} (NFR-24).
     */
    public static class RuleEntry implements Serializable {

        /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
        @Serial
        private static final long serialVersionUID = 1L;

        /** The alert type name; an unknown name is rejected by the settings check (FR-89). */
        private final String alertType;
        /** Whether alerts of this type are raised. */
        private final boolean enabled;
        /** The severity name. */
        private final String severity;
        /** The threshold (approach distance or reminder minutes), or null if the type has none. */
        private final Double threshold;

        /**
         * Creates a rule entry.
         *
         * @param alertType the name of the alert type
         * @param enabled whether the type is raised
         * @param severity the name of the severity
         * @param threshold the threshold, or null if the type has none
         */
        public RuleEntry(String alertType, boolean enabled, String severity, Double threshold) {
            this.alertType = alertType;
            this.enabled = enabled;
            this.severity = severity;
            this.threshold = threshold;
        }

        /**
         * Returns the name of the alert type.
         *
         * @return the type name
         */
        public String getAlertType() {
            return alertType;
        }

        /**
         * Tells whether alerts of the type are raised.
         *
         * @return {@code true} if enabled
         */
        public boolean isEnabled() {
            return enabled;
        }

        /**
         * Returns the name of the severity.
         *
         * @return the severity name
         */
        public String getSeverity() {
            return severity;
        }

        /**
         * Returns the threshold.
         *
         * @return the threshold, or {@code null} if the type has none
         */
        public Double getThreshold() {
            return threshold;
        }
    }
}
