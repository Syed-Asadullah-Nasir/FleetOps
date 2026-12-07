package com.fleetops.repository;

import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SystemSetting;
import java.util.List;

/** Storage of system settings and alert rules (FR-33, FR-40). */
public interface SettingsRepository extends Repository<SystemSetting, Integer> {

    /** Finds a setting by its name. */
    SystemSetting get(String key);

    /** Returns all alert rules. */
    List<AlertRule> getRules();

    /** Stores an alert rule. */
    void saveRule(AlertRule rule);
}
