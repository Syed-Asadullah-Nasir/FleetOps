package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class JdbcSettingsRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private JdbcSettingsRepository repository;
    private User admin;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        repository = new JdbcSettingsRepository(db.databaseManager());
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
    }

    @Test
    void getFindsASettingByNameWithItsUser() {
        repository.save(new SystemSetting("fuel.reserve.t", "20", admin));
        repository.save(new SystemSetting("fuel.burn.default", "0.25", admin));

        SystemSetting found = repository.get("fuel.burn.default");

        assertEquals("0.25", found.getValue());
        assertEquals("ada", found.getUpdatedBy().getUsername());
        assertNull(found.getUpdatedBy().getPasswordHash());
        assertNotEquals(0, found.getSettingId());
        assertNull(repository.get("no.such.key"));
    }

    @Test
    void saveInsertsThenUpdatesWithoutAddingRows() {
        SystemSetting setting = new SystemSetting("fuel.reserve.t", "20", admin);
        assertSame(setting, repository.save(setting));
        assertNotEquals(0, setting.getSettingId());

        setting.setValue("25");
        repository.save(setting);

        assertEquals(1, db.countUnchecked("system_settings"));
        assertEquals("25", repository.findById(setting.getSettingId()).orElseThrow().getValue());
    }

    @Test
    void findAllAndFindByIdAndDelete() {
        SystemSetting a = repository.save(new SystemSetting("a", "1", admin));
        repository.save(new SystemSetting("b", "2", admin));

        assertEquals(List.of("a", "b"), repository.findAll().stream().map(SystemSetting::getKey).toList());
        assertTrue(repository.findById(999).isEmpty());

        repository.delete(999);
        assertEquals(2, db.countUnchecked("system_settings"));
        repository.delete(a.getSettingId());
        assertEquals(1, db.countUnchecked("system_settings"));
    }

    @Test
    void settingNamesAreUniqueAndAnErrorBecomesAFleetOpsException() {
        repository.save(new SystemSetting("same", "1", admin));

        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> repository.save(new SystemSetting("same", "2", admin)));

        assertTrue(e.getCause() instanceof SQLException);
        assertFalse(e.getMessage().contains("SQL"));
    }

    @Test
    void updatingAMissingSettingIsReportedAndAUserIsRequired() {
        SystemSetting gone = new SystemSetting("gone", "1", admin);
        gone.setSettingId(999);

        assertThrows(FleetOpsException.class, () -> repository.save(gone));
        assertThrows(IllegalArgumentException.class, () -> repository.save(new SystemSetting("x", "1", null)));
        assertThrows(NullPointerException.class, () -> repository.get(null));
        assertThrows(NullPointerException.class, () -> repository.save(null));
        assertThrows(NullPointerException.class, () -> repository.findById(null));
        assertThrows(NullPointerException.class, () -> repository.delete(null));
        assertThrows(NullPointerException.class, () -> new JdbcSettingsRepository(null));
    }

    @Test
    void settingInputIsStoredAsDataAndNeverRunAsSql() {
        repository.save(new SystemSetting("k", "1'; DROP TABLE system_settings; --", admin));

        assertEquals("1'; DROP TABLE system_settings; --", repository.get("k").getValue());
        assertNull(repository.get("' OR '1'='1"));
        assertEquals(1, db.countUnchecked("system_settings"));
    }

    @Test
    void ruleWithAndWithoutThresholdRoundTrips() {
        AlertRule approach = new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 5.5, true,
                AlertSeverity.WARNING, admin);
        AlertRule noRoute = new AlertRule(AlertType.NO_ROUTE, null, false, AlertSeverity.CRITICAL, admin);

        repository.saveRule(approach);
        repository.saveRule(noRoute);

        assertNotEquals(0, approach.getRuleId());
        List<AlertRule> rules = repository.getRules();
        assertEquals(2, rules.size());
        assertEquals(AlertType.APPROACHING_RESTRICTED_AREA, rules.get(0).getAlertType());
        assertEquals(5.5, rules.get(0).getThreshold());
        assertTrue(rules.get(0).isEnabled());
        assertEquals(AlertSeverity.WARNING, rules.get(0).getSeverity());
        assertNull(rules.get(1).getThreshold());
        assertFalse(rules.get(1).isEnabled());
        assertEquals("ada", rules.get(1).getUpdatedBy().getUsername());
    }

    @Test
    void aSavedRuleIsUpdatedInPlace() {
        AlertRule rule = new AlertRule(AlertType.LOW_FUEL, 10.0, true, AlertSeverity.WARNING, admin);
        repository.saveRule(rule);

        rule.setEnabled(false);
        rule.setSeverity(AlertSeverity.CRITICAL);
        rule.setThreshold(null);
        repository.saveRule(rule);

        assertEquals(1, db.countUnchecked("alert_rules"));
        AlertRule loaded = repository.getRules().get(0);
        assertFalse(loaded.isEnabled());
        assertEquals(AlertSeverity.CRITICAL, loaded.getSeverity());
        assertNull(loaded.getThreshold());
    }

    @Test
    void thereIsOneRulePerAlertTypeAndRuleProblemsAreReported() {
        repository.saveRule(new AlertRule(AlertType.LOW_FUEL, 10.0, true, AlertSeverity.WARNING, admin));
        AlertRule gone = new AlertRule(AlertType.NO_ROUTE, null, true, AlertSeverity.CRITICAL, admin);
        gone.setRuleId(999);

        assertThrows(FleetOpsException.class,
                () -> repository.saveRule(new AlertRule(AlertType.LOW_FUEL, 1.0, true, AlertSeverity.INFORMATION,
                        admin)));
        assertThrows(FleetOpsException.class, () -> repository.saveRule(gone));
        assertThrows(IllegalArgumentException.class, () -> repository.saveRule(
                new AlertRule(AlertType.NO_ROUTE, null, true, AlertSeverity.CRITICAL, null)));
        assertThrows(NullPointerException.class, () -> repository.saveRule(null));
        assertEquals(1, repository.getRules().size());
    }

    @Test
    void thereAreNoRulesAtFirst() {
        assertTrue(repository.getRules().isEmpty());
        assertTrue(repository.findAll().isEmpty());
    }
}
