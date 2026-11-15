package com.fleetops.service.admin;

import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * An in-memory {@link SettingsRepository} for service tests. Like a database it hands out copies, so a
 * change only counts once it is saved. {@link #unitOfWork()} gives a transaction that restores the stored
 * data when the work fails, and {@link #beforeRuleSave} can make a save fail.
 */
class FakeSettingsRepository implements SettingsRepository {

    private List<SystemSetting> settings = new ArrayList<>();
    private List<AlertRule> rules = new ArrayList<>();
    private int nextId = 1;
    /** How many settings and rules were saved. */
    int writes;
    /** Runs at the start of every rule save, for example to throw. */
    Consumer<AlertRule> beforeRuleSave = rule -> { };

    @Override
    public SystemSetting get(String key) {
        return settings.stream().filter(s -> s.getKey().equals(key)).findFirst().map(FakeSettingsRepository::copy)
                .orElse(null);
    }

    @Override
    public Optional<SystemSetting> findById(Integer id) {
        return settings.stream().filter(s -> s.getSettingId() == id).findFirst().map(FakeSettingsRepository::copy);
    }

    @Override
    public List<SystemSetting> findAll() {
        return settings.stream().map(FakeSettingsRepository::copy).toList();
    }

    @Override
    public SystemSetting save(SystemSetting setting) {
        writes++;
        if (setting.getSettingId() == 0) {
            setting.setSettingId(nextId++);
        } else {
            settings.removeIf(s -> s.getSettingId() == setting.getSettingId());
        }
        settings.add(copy(setting));
        return setting;
    }

    @Override
    public void delete(Integer id) {
        settings.removeIf(s -> s.getSettingId() == id);
    }

    @Override
    public List<AlertRule> getRules() {
        return rules.stream().map(FakeSettingsRepository::copy).toList();
    }

    @Override
    public void saveRule(AlertRule rule) {
        beforeRuleSave.accept(rule);
        writes++;
        if (rule.getRuleId() == 0) {
            rule.setRuleId(nextId++);
        } else {
            rules.removeIf(r -> r.getRuleId() == rule.getRuleId());
        }
        rules.add(copy(rule));
    }

    /** The stored value of a setting, or null. */
    String value(String key) {
        SystemSetting setting = get(key);
        return setting == null ? null : setting.getValue();
    }

    /** The stored rule of a type, or null. */
    AlertRule rule(AlertType type) {
        return getRules().stream().filter(r -> r.getAlertType() == type).findFirst().orElse(null);
    }

    /** A transaction that puts the stored data back if the work throws, like a rollback. */
    UnitOfWork unitOfWork() {
        return new UnitOfWork() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                List<SystemSetting> savedSettings = new ArrayList<>(settings);
                List<AlertRule> savedRules = new ArrayList<>(rules);
                try {
                    return work.get();
                } catch (RuntimeException e) {
                    settings = savedSettings;
                    rules = savedRules;
                    throw e;
                }
            }

            @Override
            public void afterCommit(Runnable action) {
                action.run();
            }
        };
    }

    private static SystemSetting copy(SystemSetting s) {
        SystemSetting c = new SystemSetting(s.getKey(), s.getValue(), s.getUpdatedBy());
        c.setSettingId(s.getSettingId());
        c.setUpdatedAt(s.getUpdatedAt());
        return c;
    }

    private static AlertRule copy(AlertRule r) {
        AlertRule c = new AlertRule(r.getAlertType(), r.getThreshold(), r.isEnabled(), r.getSeverity(), r.getUpdatedBy());
        c.setRuleId(r.getRuleId());
        return c;
    }
}
