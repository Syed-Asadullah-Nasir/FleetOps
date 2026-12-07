package com.fleetops.service.admin;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SettingsData;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.ReportRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.security.AccessControl;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.service.voyage.FuelService;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Reads settings and saves, exports and restores settings snapshots (FR-63, FR-64, FR-65, FR-89). */
public class SettingsService {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_VALUE_LENGTH = 255;
    public static final String ACTION_RESTORE = "RESTORE";
    public static final String ACTION_RESTORE_FILE = "RESTORE_FILE";
    public static final int FILE_SNAPSHOT_ID = 0;

    private static final String WHAT = "settings snapshot";
    private static final int MAX_PROBLEMS_SHOWN = 10;

    private static final Map<String, Limit> LIMITS = Map.of(
            PositionCheck.TOLERANCE_KEY, new Limit(PositionCheck.MAX_TOLERANCE_NM, true, "NM"),
            FuelService.BURN_KEY, new Limit(VesselService.MAX_BURN_T_PER_NM, false, "t/NM"),
            FuelService.RESERVE_KEY, new Limit(VesselService.MAX_FUEL_T, true, "t"));

    private final SettingsRepository settings;
    private final ReportRepository snapshots;
    private final UnitOfWork work;
    private final AuthService auth;
    private final AuditService audit;

    /** Creates the service. */
    public SettingsService(SettingsRepository settings, ReportRepository snapshots, UnitOfWork work,
                           AuthService auth, AuditService audit) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.work = Objects.requireNonNull(work, "work");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.audit = Objects.requireNonNull(audit, "audit");
    }

    /** Returns the value of a setting. */
    public String getSetting(String key) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(key, "key");
        SystemSetting setting = settings.get(key);
        return setting == null ? null : setting.getValue();
    }

    /** Sets the tolerance within which a port or vessel position may lie outside the navigable water (FR-14). */
    public void setPositionToleranceNm(double nauticalMiles) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String text = Double.isFinite(nauticalMiles)
                ? BigDecimal.valueOf(nauticalMiles).stripTrailingZeros().toPlainString() : String.valueOf(nauticalMiles);
        String problem = checkSetting(PositionCheck.TOLERANCE_KEY, text);
        if (problem != null) {
            throw new ValidationException(PositionCheck.TOLERANCE_KEY, "The position tolerance must be a number from 0 up to "
                    + PositionCheck.MAX_TOLERANCE_NM + " NM.");
        }
        writeSetting(PositionCheck.TOLERANCE_KEY, text, admin);
    }

    /** Saves the current settings and alert rules as a snapshot in the database (FR-63). */
    public SettingsSnapshot saveSnapshot(String name) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > MAX_NAME_LENGTH) {
            throw new ValidationException("name", "The snapshot name must have 1 to " + MAX_NAME_LENGTH + " characters.");
        }
        Map<String, String> values = new LinkedHashMap<>();
        settings.findAll().forEach(s -> values.put(s.getKey(), s.getValue()));
        List<SettingsData.RuleEntry> rules = settings.getRules().stream()
                .map(r -> new SettingsData.RuleEntry(r.getAlertType().name(), r.isEnabled(), r.getSeverity().name(),
                        r.getThreshold()))
                .toList();
        SettingsData data = new SettingsData(clean, LocalDateTime.now(), values, rules);
        SettingsSnapshot snapshot = new SettingsSnapshot(clean, admin, SerialCodec.toBytes(data));
        snapshot.setCreatedAt(data.getCreatedAt());
        snapshots.saveSnapshot(snapshot);
        return snapshot;
    }

    /** Returns the stored snapshots, newest first, so that one can be chosen to restore or export (FR-64). */
    public List<SettingsSnapshot> listSnapshots() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        List<SettingsSnapshot> all = new ArrayList<>(snapshots.findAllSnapshots());
        all.sort(Comparator.comparing(SettingsSnapshot::getCreatedAt).reversed()
                .thenComparing(SettingsSnapshot::getSnapshotId, Comparator.reverseOrder()));
        return all;
    }

    /** Writes a stored snapshot to a file (FR-63). */
    public void exportSnapshot(int snapshotId, Path file) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        SerialCodec.writeFile(file, find(snapshotId).getPayload(), WHAT);
    }

    /** Restores a snapshot from the database and applies its settings (FR-64). */
    public void restoreSnapshot(int snapshotId, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        SettingsSnapshot snapshot = find(snapshotId);
        restore(SerialCodec.fromBytes(snapshot.getPayload(), SettingsData.class, WHAT), confirmed, admin,
                ACTION_RESTORE, snapshotId, snapshot.getName());
    }

    /** Restores a snapshot from an exported file and applies its settings (FR-64). */
    public void restoreFromFile(Path file, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        SettingsData data = SerialCodec.fromBytes(SerialCodec.readFile(file, WHAT), SettingsData.class, WHAT);
        restore(data, confirmed, admin, ACTION_RESTORE_FILE, FILE_SNAPSHOT_ID, data.getName());
    }

    private SettingsSnapshot find(int snapshotId) {
        return snapshots.findSnapshot(snapshotId).orElseThrow(() -> new ValidationException("snapshotId",
                "The snapshot no longer exists. Please reload the list."));
    }

    private void restore(SettingsData data, boolean confirmed, User admin, String action, int snapshotId,
                         String snapshotName) {
        Checked checked = check(data);
        if (!confirmed) {
            throw new ValidationException("confirmed",
                    "Restoring replaces the current settings. Please confirm to continue.");
        }
        work.inTransaction(() -> {
            checked.settings().forEach((key, value) -> writeSetting(key, value, admin));
            checked.rules().forEach(rule -> writeRule(rule, admin));
            audit.record(admin, AuditEntityType.SETTINGS_SNAPSHOT, snapshotId, action, null, snapshotName);
            return null;
        });
    }

    private void writeSetting(String key, String value, User admin) {
        SystemSetting setting = settings.get(key);
        if (setting == null) {
            settings.save(new SystemSetting(key, value, admin));
        } else {
            setting.setValue(value);
            setting.setUpdatedBy(admin);
            setting.setUpdatedAt(LocalDateTime.now());
            settings.save(setting);
        }
    }

    private void writeRule(CheckedRule checked, User admin) {
        AlertRule rule = settings.getRules().stream().filter(r -> r.getAlertType() == checked.type()).findFirst()
                .orElseGet(() -> new AlertRule(checked.type(), null, true, checked.severity(), admin));
        rule.setEnabled(checked.enabled());
        rule.setSeverity(checked.severity());
        rule.setThreshold(checked.threshold());
        rule.setUpdatedBy(admin);
        settings.saveRule(rule);
    }

    private static Checked check(SettingsData data) {
        List<String> problems = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : data.getSettings().entrySet()) {
            String problem = checkSetting(entry.getKey(), entry.getValue());
            if (problem == null) {
                values.put(entry.getKey(), entry.getValue().trim());
            } else {
                problems.add(problem);
            }
        }
        List<CheckedRule> rules = new ArrayList<>();
        Set<AlertType> seen = new HashSet<>();
        for (SettingsData.RuleEntry entry : data.getRules()) {
            String problem = entry == null ? "An alert rule is empty." : checkRule(entry, seen, rules);
            if (problem != null) {
                problems.add(problem);
            }
        }
        if (!problems.isEmpty()) {
            StringBuilder message = new StringBuilder("The settings snapshot was not restored because it contains "
                    + "values that are not allowed:");
            problems.stream().limit(MAX_PROBLEMS_SHOWN).forEach(p -> message.append("\n- ").append(p));
            if (problems.size() > MAX_PROBLEMS_SHOWN) {
                message.append("\n- and ").append(problems.size() - MAX_PROBLEMS_SHOWN).append(" more");
            }
            message.append("\nThe current settings were not changed.");
            throw new ValidationException("snapshot", message.toString());
        }
        return new Checked(values, rules);
    }

    private static String checkSetting(String key, String value) {
        Limit limit = key == null ? null : LIMITS.get(key);
        if (limit == null) {
            return "The setting \"" + key + "\" is not known.";
        }
        if (value == null || value.isBlank() || value.length() > MAX_VALUE_LENGTH) {
            return "The setting " + key + " has no usable value.";
        }
        double number;
        try {
            number = Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return "The setting " + key + " must be a number but is \"" + value + "\".";
        }
        boolean ok = !Double.isNaN(number) && number <= limit.max() && (limit.zeroAllowed() ? number >= 0 : number > 0);
        if (ok) {
            return null;
        }
        return "The setting " + key + " must be " + (limit.zeroAllowed() ? "from 0" : "greater than 0") + " up to "
                + limit.max() + " " + limit.unit() + " but is \"" + value + "\".";
    }

    private static String checkRule(SettingsData.RuleEntry entry, Set<AlertType> seen, List<CheckedRule> rules) {
        AlertType type;
        AlertSeverity severity;
        try {
            type = AlertType.valueOf(String.valueOf(entry.getAlertType()));
        } catch (IllegalArgumentException e) {
            return "The alert type \"" + entry.getAlertType() + "\" is not known.";
        }
        try {
            severity = AlertSeverity.valueOf(String.valueOf(entry.getSeverity()));
        } catch (IllegalArgumentException e) {
            return "The severity \"" + entry.getSeverity() + "\" of the alert type " + type + " is not known.";
        }
        if (!seen.add(type)) {
            return "The alert type " + type + " appears more than once.";
        }
        Double threshold;
        try {
            threshold = AlertService.checkThreshold(type, entry.getThreshold());
        } catch (ValidationException e) {
            return "Alert type " + type + ": " + e.getMessage();
        }
        rules.add(new CheckedRule(type, entry.isEnabled(), severity, threshold));
        return null;
    }

    private record Limit(double max, boolean zeroAllowed, String unit) {
    }

    private record CheckedRule(AlertType type, boolean enabled, AlertSeverity severity, Double threshold) {
    }

    private record Checked(Map<String, String> settings, List<CheckedRule> rules) {
    }
}
