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

/**
 * Reads settings and saves, exports and restores settings snapshots (FR-63, FR-64, FR-65, FR-89).
 *
 * <p>A snapshot holds the system settings (the position tolerance and the fuel settings) and the alert
 * rules. It is saved as Java serialization of a {@link SettingsData} in the database and can be exported to
 * a file (FR-63).
 *
 * <p>Restoring (FR-64) first reads the snapshot and checks every value against the allowed ranges (FR-89):
 * unknown setting names, values out of range and unknown alert types or severities are rejected, all
 * problems listed together. A damaged file or a file from an incompatible version is rejected as well
 * (FR-65, NFR-24). Only a snapshot that passed every check and was confirmed is applied, in one transaction
 * (NFR-07), so a rejected snapshot leaves the current settings unchanged. Settings and rules that are not in
 * the snapshot are kept as they are.
 *
 * <p>Only the Administrator may save, export and restore snapshots (NFR-11); every logged-in user may read a
 * setting.
 *
 * <p>Every restore that is applied is written to the audit log with the Administrator and the time (NFR-13),
 * inside the same transaction as the settings, so either both are stored or neither. A restore from the
 * database is logged as {@value #ACTION_RESTORE} for the snapshot id; a restore from a file has no stored
 * snapshot and is logged as {@value #ACTION_RESTORE_FILE} with the id {@value #FILE_SNAPSHOT_ID}. A rejected
 * or unconfirmed restore changes nothing and logs nothing.
 */
public class SettingsService {

    /** The longest snapshot name, as in the database column. */
    public static final int MAX_NAME_LENGTH = 100;

    /** The longest value of a setting, as in the database column. */
    public static final int MAX_VALUE_LENGTH = 255;

    /** Audit action for a restore of a stored snapshot. */
    public static final String ACTION_RESTORE = "RESTORE";

    /** Audit action for a restore from an exported file. */
    public static final String ACTION_RESTORE_FILE = "RESTORE_FILE";

    /** The audit entity id of a restore from a file, which has no stored snapshot. */
    public static final int FILE_SNAPSHOT_ID = 0;

    private static final String WHAT = "settings snapshot";
    private static final int MAX_PROBLEMS_SHOWN = 10;

    /** The allowed range of each known setting; a setting that is not listed is not allowed. */
    private static final Map<String, Limit> LIMITS = Map.of(
            PositionCheck.TOLERANCE_KEY, new Limit(PositionCheck.MAX_TOLERANCE_NM, true, "NM"),
            FuelService.BURN_KEY, new Limit(VesselService.MAX_BURN_T_PER_NM, false, "t/NM"),
            FuelService.RESERVE_KEY, new Limit(VesselService.MAX_FUEL_T, true, "t"));

    private final SettingsRepository settings;
    private final ReportRepository snapshots;
    private final UnitOfWork work;
    private final AuthService auth;
    private final AuditService audit;

    /**
     * Creates the service.
     *
     * @param settings where settings and alert rules are stored
     * @param snapshots where snapshots are stored
     * @param work runs a restore in one transaction; it must cover the repositories given here and the
     *        repository behind {@code audit}
     * @param auth tells who is logged in
     * @param audit records the restores (NFR-13); it must write through a repository that joins {@code work}
     *        (the JDBC audit repository for the JDBC unit of work)
     */
    public SettingsService(SettingsRepository settings, ReportRepository snapshots, UnitOfWork work,
                           AuthService auth, AuditService audit) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.work = Objects.requireNonNull(work, "work");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.audit = Objects.requireNonNull(audit, "audit");
    }

    /**
     * Returns the value of a setting.
     *
     * @param key the setting name, for example {@code fuel.reserve.min.t}
     * @return the stored value, or {@code null} if the setting has never been stored
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public String getSetting(String key) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(key, "key");
        SystemSetting setting = settings.get(key);
        return setting == null ? null : setting.getValue();
    }

    /**
     * Sets the tolerance within which a port or vessel position may lie outside the navigable water
     * (FR-14). The allowed range is the one a restored snapshot is checked against (FR-89).
     *
     * @param nauticalMiles the tolerance, from 0 to {@value PositionCheck#MAX_TOLERANCE_NM} NM
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the value is outside the allowed range; nothing is changed then
     */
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

    /**
     * Saves the current settings and alert rules as a snapshot in the database (FR-63).
     *
     * @param name the snapshot name, 1 to {@value #MAX_NAME_LENGTH} characters
     * @return the stored snapshot
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the name is empty or too long
     */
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

    /**
     * Returns the stored snapshots, newest first, so that one can be chosen to restore or export (FR-64).
     *
     * @return the snapshots, possibly empty
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     */
    public List<SettingsSnapshot> listSnapshots() {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        List<SettingsSnapshot> all = new ArrayList<>(snapshots.findAllSnapshots());
        all.sort(Comparator.comparing(SettingsSnapshot::getCreatedAt).reversed()
                .thenComparing(SettingsSnapshot::getSnapshotId, Comparator.reverseOrder()));
        return all;
    }

    /**
     * Writes a stored snapshot to a file (FR-63). An existing file is replaced.
     *
     * @param snapshotId the snapshot id
     * @param file the target file
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if there is no snapshot with this id
     * @throws com.fleetops.exception.FleetOpsException if the file cannot be written
     */
    public void exportSnapshot(int snapshotId, Path file) {
        AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        SerialCodec.writeFile(file, find(snapshotId).getPayload(), WHAT);
    }

    /**
     * Restores a snapshot from the database and applies its settings (FR-64).
     *
     * @param snapshotId the snapshot id
     * @param confirmed {@code true} once the Administrator has confirmed that the current settings are replaced
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if there is no such snapshot, a value is not allowed (FR-89), or the
     *         restore has not been confirmed; nothing is changed and nothing is logged
     * @throws com.fleetops.exception.FleetOpsException if the stored data is damaged or incompatible
     */
    public void restoreSnapshot(int snapshotId, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        SettingsSnapshot snapshot = find(snapshotId);
        restore(SerialCodec.fromBytes(snapshot.getPayload(), SettingsData.class, WHAT), confirmed, admin,
                ACTION_RESTORE, snapshotId, snapshot.getName());
    }

    /**
     * Restores a snapshot from an exported file and applies its settings (FR-64). The snapshot is not added
     * to the database.
     *
     * @param file the exported file
     * @param confirmed {@code true} once the Administrator has confirmed that the current settings are replaced
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if a value is not allowed (FR-89) or the restore has not been confirmed;
     *         nothing is changed
     * @throws com.fleetops.exception.FleetOpsException with a clear message if the file cannot be read, is
     *         damaged or is from an incompatible version (FR-65); nothing is changed
     */
    public void restoreFromFile(Path file, boolean confirmed) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        Objects.requireNonNull(file, "file");
        SettingsData data = SerialCodec.fromBytes(SerialCodec.readFile(file, WHAT), SettingsData.class, WHAT);
        restore(data, confirmed, admin, ACTION_RESTORE_FILE, FILE_SNAPSHOT_ID, data.getName());
    }

    // --- restoring -----------------------------------------------------------------------------------

    private SettingsSnapshot find(int snapshotId) {
        return snapshots.findSnapshot(snapshotId).orElseThrow(() -> new ValidationException("snapshotId",
                "The snapshot no longer exists. Please reload the list."));
    }

    /**
     * Checks everything, asks for the confirmation, and only then writes the settings, the rules and the audit
     * entry, all in one transaction.
     */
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

    /** FR-89: every value must be inside its allowed range; all problems are collected and reported together. */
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
