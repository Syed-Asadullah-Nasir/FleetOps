package com.fleetops.repository.jdbc;

import static com.fleetops.repository.jdbc.JdbcSupport.USER_COLUMNS;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.SettingsRepository;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC implementation of {@link SettingsRepository} (NFR-12, NFR-23).
 *
 * <p>Every statement is a {@link PreparedStatement} with parameters. The methods use
 * {@link DatabaseManager#getConnection()}, so they join a transaction opened with
 * {@link DatabaseManager#begin()} and otherwise commit on their own.
 */
public class JdbcSettingsRepository implements SettingsRepository {

    private static final String SELECT_SETTING = "SELECT s.setting_id, s.setting_key, s.setting_value, "
            + "s.updated_at, " + USER_COLUMNS + " FROM system_settings s JOIN users u ON u.user_id = s.updated_by";
    private static final String SELECT_RULE = "SELECT r.rule_id, r.alert_type, r.threshold_value, r.enabled, "
            + "r.severity, " + USER_COLUMNS + " FROM alert_rules r JOIN users u ON u.user_id = r.updated_by";

    private final DatabaseManager db;

    /**
     * Creates the repository.
     *
     * @param db where connections come from
     */
    public JdbcSettingsRepository(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    @Override
    public SystemSetting get(String key) {
        Objects.requireNonNull(key, "key");
        return JdbcSupport.execute(db, "The setting could not be loaded because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT_SETTING + " WHERE s.setting_key = ?")) {
                ps.setString(1, key);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? readSetting(rs) : null;
                }
            }
        });
    }

    @Override
    public Optional<SystemSetting> findById(Integer id) {
        Objects.requireNonNull(id, "id");
        return JdbcSupport.execute(db, "The setting could not be loaded because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement(SELECT_SETTING + " WHERE s.setting_id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(readSetting(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<SystemSetting> findAll() {
        return JdbcSupport.execute(db, "The settings could not be loaded because of a database problem.", c -> {
            List<SystemSetting> settings = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_SETTING + " ORDER BY s.setting_id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    settings.add(readSetting(rs));
                }
            }
            return settings;
        });
    }

    @Override
    public SystemSetting save(SystemSetting setting) {
        Objects.requireNonNull(setting, "setting");
        JdbcSupport.requireSavedUser(setting.getUpdatedBy(), "who updated the setting");
        return JdbcSupport.execute(db, "The setting could not be saved because of a database problem.", c -> {
            if (setting.getSettingId() == 0) {
                insertSetting(c, setting);
            } else {
                updateSetting(c, setting);
            }
            return setting;
        });
    }

    private void insertSetting(Connection c, SystemSetting setting) throws SQLException {
        String sql = "INSERT INTO system_settings (updated_by, setting_key, setting_value, updated_at) "
                + "VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, setting.getUpdatedBy().getUserId());
            ps.setString(2, setting.getKey());
            ps.setString(3, setting.getValue());
            ps.setObject(4, setting.getUpdatedAt());
            ps.executeUpdate();
            setting.setSettingId(generatedKey(ps));
        }
    }

    private void updateSetting(Connection c, SystemSetting setting) throws SQLException {
        String sql = "UPDATE system_settings SET updated_by = ?, setting_key = ?, setting_value = ?, "
                + "updated_at = ? WHERE setting_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, setting.getUpdatedBy().getUserId());
            ps.setString(2, setting.getKey());
            ps.setString(3, setting.getValue());
            ps.setObject(4, setting.getUpdatedAt());
            ps.setInt(5, setting.getSettingId());
            requireOneRow(ps.executeUpdate(), "setting");
        }
    }

    @Override
    public void delete(Integer id) {
        Objects.requireNonNull(id, "id");
        JdbcSupport.execute(db, "The setting could not be deleted because of a database problem.", c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM system_settings WHERE setting_id = ?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public List<AlertRule> getRules() {
        return JdbcSupport.execute(db, "The alert rules could not be loaded because of a database problem.", c -> {
            List<AlertRule> rules = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_RULE + " ORDER BY r.rule_id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rules.add(readRule(rs));
                }
            }
            return rules;
        });
    }

    @Override
    public void saveRule(AlertRule rule) {
        Objects.requireNonNull(rule, "rule");
        JdbcSupport.requireSavedUser(rule.getUpdatedBy(), "who updated the alert rule");
        JdbcSupport.execute(db, "The alert rule could not be saved because of a database problem.", c -> {
            if (rule.getRuleId() == 0) {
                insertRule(c, rule);
            } else {
                updateRule(c, rule);
            }
            return null;
        });
    }

    private void insertRule(Connection c, AlertRule rule) throws SQLException {
        String sql = "INSERT INTO alert_rules (updated_by, alert_type, threshold_value, enabled, severity) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindRule(ps, rule);
            ps.executeUpdate();
            rule.setRuleId(generatedKey(ps));
        }
    }

    private void updateRule(Connection c, AlertRule rule) throws SQLException {
        String sql = "UPDATE alert_rules SET updated_by = ?, alert_type = ?, threshold_value = ?, enabled = ?, "
                + "severity = ? WHERE rule_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bindRule(ps, rule);
            ps.setInt(6, rule.getRuleId());
            requireOneRow(ps.executeUpdate(), "alert rule");
        }
    }

    private static void bindRule(PreparedStatement ps, AlertRule rule) throws SQLException {
        ps.setInt(1, rule.getUpdatedBy().getUserId());
        ps.setString(2, rule.getAlertType().name());
        if (rule.getThreshold() == null) {
            ps.setNull(3, Types.DECIMAL);
        } else {
            ps.setBigDecimal(3, BigDecimal.valueOf(rule.getThreshold()));
        }
        ps.setBoolean(4, rule.isEnabled());
        ps.setString(5, rule.getSeverity().name());
    }

    private static SystemSetting readSetting(ResultSet rs) throws SQLException {
        SystemSetting setting = new SystemSetting();
        setting.setSettingId(rs.getInt("setting_id"));
        setting.setKey(rs.getString("setting_key"));
        setting.setValue(rs.getString("setting_value"));
        setting.setUpdatedAt(rs.getObject("updated_at", LocalDateTime.class));
        setting.setUpdatedBy(JdbcSupport.readUser(rs));
        return setting;
    }

    private static AlertRule readRule(ResultSet rs) throws SQLException {
        AlertRule rule = new AlertRule();
        rule.setRuleId(rs.getInt("rule_id"));
        rule.setAlertType(AlertType.valueOf(rs.getString("alert_type")));
        BigDecimal threshold = rs.getBigDecimal("threshold_value");
        rule.setThreshold(threshold == null ? null : threshold.doubleValue());
        rule.setEnabled(rs.getBoolean("enabled"));
        rule.setSeverity(AlertSeverity.valueOf(rs.getString("severity")));
        rule.setUpdatedBy(JdbcSupport.readUser(rs));
        return rule;
    }

    private static int generatedKey(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("The database did not return the new id");
            }
            return keys.getInt(1);
        }
    }

    private static void requireOneRow(int rows, String what) {
        if (rows != 1) {
            throw new FleetOpsException("The " + what + " to update no longer exists.");
        }
    }
}
