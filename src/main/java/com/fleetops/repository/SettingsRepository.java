package com.fleetops.repository;

import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SystemSetting;
import java.util.List;

/**
 * Storage of system settings and alert rules (FR-33, FR-40).
 *
 * <p>The basic operations of {@link Repository} work on {@link SystemSetting}.
 */
public interface SettingsRepository extends Repository<SystemSetting, Integer> {

    /**
     * Finds a setting by its name.
     *
     * @param key the setting name, for example {@code fuel.reserve.t}
     * @return the setting, or {@code null} if there is none with this name
     */
    SystemSetting get(String key);

    /**
     * Returns all alert rules.
     *
     * @return the rules ordered by id, possibly empty
     */
    List<AlertRule> getRules();

    /**
     * Stores an alert rule. A new rule (id 0) is inserted and receives its id. The catalog does not
     * list this method, but the Administrator must be able to change alert rules (FR-40).
     *
     * @param rule the rule; {@code getUpdatedBy()} must be a saved user
     */
    void saveRule(AlertRule rule);
}
