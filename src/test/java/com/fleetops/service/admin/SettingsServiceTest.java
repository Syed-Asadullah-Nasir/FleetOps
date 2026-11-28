package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SettingsData;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.auth.AuthService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests of {@link SettingsService} with in-memory repositories (FR-63 to FR-65, FR-89, NFR-11, NFR-24). */
@Tag("unit")
class SettingsServiceTest {

    private static final String TOLERANCE = "position.tolerance.nm";
    private static final String BURN = "fuel.burn.default.t_per_nm";
    private static final String RESERVE = "fuel.reserve.min.t";
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 11, 16, 9, 0);

    private static final User ADMIN = saved(new User("ada", "h", "Ada Admin", Role.ADMINISTRATOR), 1);
    private static final User DISPATCHER = saved(new User("dina", "h", "Dina", Role.DISPATCHER), 2);
    private static final User OPERATOR = saved(new User("omar", "h", "Omar", Role.VESSEL_OPERATOR), 3);

    private final FakeSettingsRepository settings = new FakeSettingsRepository();
    private final FakeReportRepository snapshots = new FakeReportRepository();
    private final AuthService auth = mock(AuthService.class);
    private final AuditService audit = mock(AuditService.class);
    private SettingsService service;

    private static User saved(User user, int id) {
        user.setUserId(id);
        return user;
    }

    @BeforeEach
    void setUp() {
        when(auth.currentUser()).thenReturn(ADMIN);
        service = new SettingsService(settings, snapshots, settings.unitOfWork(), auth, audit);
        settings.save(new SystemSetting(TOLERANCE, "0.5", ADMIN));
        settings.save(new SystemSetting(BURN, "1.5", ADMIN));
        settings.save(new SystemSetting(RESERVE, "100", ADMIN));
        settings.saveRule(new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, 5.0, true, AlertSeverity.WARNING, ADMIN));
        settings.saveRule(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.WARNING, ADMIN));
        settings.writes = 0;
    }

    /** Stores a snapshot with the given content, as if it had been exported by another version or hand-edited. */
    private int storeSnapshot(Map<String, String> values, List<SettingsData.RuleEntry> rules) {
        SettingsSnapshot snapshot = new SettingsSnapshot("made by hand", ADMIN,
                SerialCodec.toBytes(new SettingsData("made by hand", TIME, values, rules)));
        snapshots.saveSnapshot(snapshot);
        return snapshot.getSnapshotId();
    }

    private static Map<String, String> values(String... keyValue) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValue.length; i += 2) {
            map.put(keyValue[i], keyValue[i + 1]);
        }
        return map;
    }

    private SystemSetting withId(String key, String value) {
        SystemSetting setting = new SystemSetting(key, value, ADMIN);
        setting.setSettingId(settings.get(key).getSettingId());
        return setting;
    }

    private AlertRule ruleWithId(AlertType type, Double threshold, boolean enabled, AlertSeverity severity) {
        AlertRule rule = new AlertRule(type, threshold, enabled, severity, DISPATCHER);
        rule.setRuleId(settings.rule(type).getRuleId());
        return rule;
    }

    private void assertSettingsUnchanged() {
        assertEquals("0.5", settings.value(TOLERANCE));
        assertEquals("1.5", settings.value(BURN));
        assertEquals("100", settings.value(RESERVE));
        assertEquals(5.0, settings.rule(AlertType.APPROACHING_RESTRICTED_AREA).getThreshold());
        assertEquals(0, settings.writes, "nothing was written");
    }

    // --- reading and saving --------------------------------------------------------------------------

    @Test
    void anyLoggedInUserCanReadASetting() {
        for (User user : new User[] {ADMIN, DISPATCHER, OPERATOR}) {
            when(auth.currentUser()).thenReturn(user);
            assertEquals("0.5", service.getSetting(TOLERANCE));
        }
        assertNull(service.getSetting("not.stored"));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.getSetting(TOLERANCE));
    }

    @Test
    void savedSnapshotHoldsTheSettingsAndTheRules() {
        SettingsSnapshot snapshot = service.saveSnapshot("  before change  ");

        assertTrue(snapshot.getSnapshotId() > 0);
        assertEquals("before change", snapshot.getName());
        assertEquals(ADMIN, snapshot.getCreatedBy());
        SettingsData data = SerialCodec.fromBytes(snapshot.getPayload(), SettingsData.class, "settings snapshot");
        assertEquals("before change", data.getName());
        assertEquals(snapshot.getCreatedAt(), data.getCreatedAt());
        assertEquals(Map.of(TOLERANCE, "0.5", BURN, "1.5", RESERVE, "100"), data.getSettings());
        assertEquals(2, data.getRules().size());
        assertEquals("APPROACHING_RESTRICTED_AREA", data.getRules().get(0).getAlertType());
        assertEquals(5.0, data.getRules().get(0).getThreshold());
    }

    @Test
    void snapshotNameMustHaveBetweenOneAndAHundredCharacters() {
        for (String bad : new String[] {null, "", "   ", "x".repeat(101)}) {
            assertThrows(ValidationException.class, () -> service.saveSnapshot(bad));
        }
        assertTrue(snapshots.snapshots.items.isEmpty());
        service.saveSnapshot("x".repeat(100));
        assertEquals(1, snapshots.snapshots.items.size());
    }

    @Test
    void snapshotsAreListedNewestFirst() {
        SettingsSnapshot older = service.saveSnapshot("older");
        older.setCreatedAt(TIME.minusDays(1));
        SettingsSnapshot newer = service.saveSnapshot("newer");
        newer.setCreatedAt(TIME);
        assertEquals(List.of(newer, older), service.listSnapshots());
    }

    // --- restoring from the database -----------------------------------------------------------------

    @Test
    void restoreBringsBackSettingsAndRulesAfterConfirmation() {
        int id = service.saveSnapshot("good state").getSnapshotId();
        settings.save(withId(TOLERANCE, "4"));
        settings.save(withId(BURN, "2"));
        settings.saveRule(ruleWithId(AlertType.APPROACHING_RESTRICTED_AREA, 50.0, false, AlertSeverity.CRITICAL));

        service.restoreSnapshot(id, true);

        assertEquals("0.5", settings.value(TOLERANCE));
        assertEquals("1.5", settings.value(BURN));
        AlertRule rule = settings.rule(AlertType.APPROACHING_RESTRICTED_AREA);
        assertEquals(5.0, rule.getThreshold());
        assertTrue(rule.isEnabled());
        assertEquals(AlertSeverity.WARNING, rule.getSeverity());
        assertEquals(ADMIN, rule.getUpdatedBy());
    }

    @Test
    void restoreWithoutConfirmationChangesNothing() {
        int id = service.saveSnapshot("good state").getSnapshotId();
        settings.save(withId(TOLERANCE, "4"));
        settings.writes = 0;

        ValidationException e = assertThrows(ValidationException.class, () -> service.restoreSnapshot(id, false));

        assertEquals("confirmed", e.getField());
        assertEquals("4", settings.value(TOLERANCE));
        assertEquals(0, settings.writes);
    }

    @Test
    void restoreKeepsSettingsAndRulesThatAreNotInTheSnapshot() {
        int id = storeSnapshot(values(TOLERANCE, "2"), List.of());

        service.restoreSnapshot(id, true);

        assertEquals("2", settings.value(TOLERANCE));
        assertEquals("1.5", settings.value(BURN));
        assertEquals(5.0, settings.rule(AlertType.APPROACHING_RESTRICTED_AREA).getThreshold());
    }

    @Test
    void restoreCreatesSettingsAndRulesThatDoNotExistYet() {
        int id = storeSnapshot(values(RESERVE, "250"),
                List.of(new SettingsData.RuleEntry("HELP_REQUEST_REMINDER", true, "CRITICAL", 20.0)));
        settings.delete(settings.get(RESERVE).getSettingId());

        service.restoreSnapshot(id, true);

        assertEquals("250", settings.value(RESERVE));
        assertEquals(20.0, settings.rule(AlertType.HELP_REQUEST_REMINDER).getThreshold());
        assertEquals(AlertSeverity.CRITICAL, settings.rule(AlertType.HELP_REQUEST_REMINDER).getSeverity());
    }

    @Test
    void missingSnapshotGivesAMessage(@TempDir Path folder) {
        assertThrows(ValidationException.class, () -> service.restoreSnapshot(99, true));
        assertThrows(ValidationException.class, () -> service.exportSnapshot(99, folder.resolve("never.fleetops")));
        assertFalse(Files.exists(folder.resolve("never.fleetops")));
    }

    // --- FR-89: values outside the allowed ranges ----------------------------------------------------

    @Test
    void valuesOutsideTheAllowedRangesAreRejectedAndNothingChanges() {
        List<Map<String, String>> bad = List.of(
                values(TOLERANCE, "10.5"), values(TOLERANCE, "-1"), values(BURN, "0"), values(BURN, "10000"),
                values(RESERVE, "-0.1"), values(RESERVE, "100000000"), values(RESERVE, "abc"),
                values(RESERVE, "NaN"), values(RESERVE, " "), values("unknown.setting", "1"));
        for (Map<String, String> values : bad) {
            int id = storeSnapshot(values, List.of());
            ValidationException e = assertThrows(ValidationException.class, () -> service.restoreSnapshot(id, true),
                    values.toString());
            assertTrue(e.getMessage().contains("not restored"), e.getMessage());
            assertTrue(e.getMessage().endsWith("The current settings were not changed."));
            assertSettingsUnchanged();
        }
    }

    @Test
    void valuesOnTheEdgeOfTheRangesAreAccepted() {
        int id = storeSnapshot(values(TOLERANCE, "10", BURN, "9999.9999", RESERVE, "0"), List.of());
        service.restoreSnapshot(id, true);
        assertEquals("10", settings.value(TOLERANCE));
        assertEquals("0", settings.value(RESERVE));
        int zero = storeSnapshot(values(TOLERANCE, "0"), List.of());
        service.restoreSnapshot(zero, true);
        assertEquals("0", settings.value(TOLERANCE));
    }

    @Test
    void badAlertRulesAreRejected() {
        List<List<SettingsData.RuleEntry>> bad = List.of(
                List.of(new SettingsData.RuleEntry("NO_SUCH_TYPE", true, "WARNING", null)),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", true, "PANIC", null)),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", true, null, null)),
                List.of(new SettingsData.RuleEntry("APPROACHING_RESTRICTED_AREA", true, "WARNING", 600.0)),
                List.of(new SettingsData.RuleEntry("APPROACHING_RESTRICTED_AREA", true, "WARNING", 0.0)),
                List.of(new SettingsData.RuleEntry("HELP_REQUEST_REMINDER", true, "WARNING", 0.5)),
                List.of(new SettingsData.RuleEntry("HELP_REQUEST_REMINDER", true, "WARNING", 2000.0)),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", true, "WARNING", null),
                        new SettingsData.RuleEntry("LOW_FUEL", false, "INFORMATION", null)));
        for (List<SettingsData.RuleEntry> rules : bad) {
            int id = storeSnapshot(values(TOLERANCE, "2"), rules);
            assertThrows(ValidationException.class, () -> service.restoreSnapshot(id, true));
            assertSettingsUnchanged();
        }
    }

    @Test
    void aThresholdOnATypeThatHasNoneIsDropped() {
        int id = storeSnapshot(values(), List.of(new SettingsData.RuleEntry("LOW_FUEL", false, "INFORMATION", 7.0)));
        service.restoreSnapshot(id, true);
        AlertRule rule = settings.rule(AlertType.LOW_FUEL);
        assertFalse(rule.isEnabled());
        assertNull(rule.getThreshold());
    }

    @Test
    void allProblemsAreListedTogetherUpToTen() {
        Map<String, String> values = values(TOLERANCE, "99", BURN, "0", RESERVE, "x", "a.b", "1");
        List<SettingsData.RuleEntry> rules = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            rules.add(new SettingsData.RuleEntry("BAD" + i, true, "WARNING", null));
        }
        int id = storeSnapshot(values, rules);

        ValidationException e = assertThrows(ValidationException.class, () -> service.restoreSnapshot(id, true));

        String message = e.getMessage();
        assertTrue(message.contains(TOLERANCE) && message.contains(BURN) && message.contains(RESERVE), message);
        assertTrue(message.contains("\"a.b\" is not known"), message);
        assertTrue(message.contains("- and 3 more"), message);
        assertSettingsUnchanged();
    }

    @Test
    void aFailureWhileApplyingRollsEverythingBack() {
        int id = storeSnapshot(values(TOLERANCE, "2", BURN, "3"),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", false, "CRITICAL", null)));
        settings.beforeRuleSave = rule -> {
            throw new FleetOpsException("The alert rule could not be saved because of a database problem.");
        };

        assertThrows(FleetOpsException.class, () -> service.restoreSnapshot(id, true));

        assertEquals("0.5", settings.value(TOLERANCE), "settings written before the failure are undone");
        assertEquals("1.5", settings.value(BURN));
        assertTrue(settings.rule(AlertType.LOW_FUEL).isEnabled());
    }

    @Test
    void damagedStoredSnapshotIsRejected() {
        SettingsSnapshot damaged = new SettingsSnapshot("broken", ADMIN, new byte[] {1, 2, 3});
        snapshots.saveSnapshot(damaged);
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> service.restoreSnapshot(damaged.getSnapshotId(), true));
        assertTrue(e.getMessage().contains("damaged"));
        assertSettingsUnchanged();
    }

    // --- export and restore from a file --------------------------------------------------------------

    @Test
    void exportedSnapshotCanBeRestoredFromTheFile(@TempDir Path folder) throws IOException {
        SettingsSnapshot snapshot = service.saveSnapshot("to file");
        Path file = folder.resolve("settings.fleetops");
        service.exportSnapshot(snapshot.getSnapshotId(), file);
        assertArrayEquals(snapshot.getPayload(), Files.readAllBytes(file));
        settings.save(withId(TOLERANCE, "4"));
        int stored = snapshots.snapshots.items.size();

        service.restoreFromFile(file, true);

        assertEquals("0.5", settings.value(TOLERANCE));
        assertEquals(stored, snapshots.snapshots.items.size(), "a restored file is not added to the database");
    }

    @Test
    void restoreFromFileNeedsConfirmationToo(@TempDir Path folder) {
        Path file = folder.resolve("settings.fleetops");
        service.exportSnapshot(service.saveSnapshot("to file").getSnapshotId(), file);
        settings.save(withId(TOLERANCE, "4"));

        assertThrows(ValidationException.class, () -> service.restoreFromFile(file, false));

        assertEquals("4", settings.value(TOLERANCE));
    }

    @Test
    void corruptFileIsRejectedWithOneMessageAndNothingChanges(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("broken.fleetops");
        byte[] content = "garbage, not a snapshot".getBytes(StandardCharsets.UTF_8);
        Files.write(file, content);

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.restoreFromFile(file, true));

        assertEquals("This settings snapshot cannot be opened because it is damaged or is not a FleetOps settings "
                + "snapshot file. Nothing was changed.", e.getMessage());
        assertSettingsUnchanged();
        assertTrue(snapshots.snapshots.items.isEmpty());
        assertEquals(0, snapshots.writes);
        assertArrayEquals(content, Files.readAllBytes(file));
    }

    @Test
    void fileWithAnotherVersionIdIsRejectedWithOneMessageAndNothingChanges(@TempDir Path folder) throws IOException {
        SettingsSnapshot snapshot = service.saveSnapshot("old version");
        Path file = folder.resolve("other-version.fleetops");
        Files.write(file, SerialCodecTest.withOtherVersionId(snapshot.getPayload(), SettingsData.class));
        int writes = snapshots.writes;

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.restoreFromFile(file, true));

        assertEquals("This settings snapshot was made by an incompatible version of FleetOps and cannot be opened. "
                + "Nothing was changed.", e.getMessage());
        assertSettingsUnchanged();
        assertEquals(writes, snapshots.writes);
    }

    @Test
    void aReportFileIsNotAcceptedAsASnapshot(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("report.fleetops");
        Files.write(file, SerialCodec.toBytes(SerialCodecTest.sampleReport()));
        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.restoreFromFile(file, true));
        assertTrue(e.getMessage().contains("not a FleetOps settings snapshot file"));
        assertSettingsUnchanged();
    }

    @Test
    void missingFileGivesAClearMessage(@TempDir Path folder) {
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> service.restoreFromFile(folder.resolve("missing.fleetops"), true));
        assertTrue(e.getMessage().startsWith("The settings snapshot file could not be read."));
        assertSettingsUnchanged();
    }

    @Test
    void fileWithBadValuesIsRejectedByTheRangeCheck(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("edited.fleetops");
        Files.write(file, SerialCodec.toBytes(new SettingsData("edited", TIME, values(TOLERANCE, "50"), List.of())));
        assertThrows(ValidationException.class, () -> service.restoreFromFile(file, true));
        assertSettingsUnchanged();
    }

    // --- permissions ---------------------------------------------------------------------------------

    @Test
    void onlyTheAdministratorMaySaveListExportAndRestore(@TempDir Path folder) {
        int id = service.saveSnapshot("kept").getSnapshotId();
        Path file = folder.resolve("x.fleetops");
        service.exportSnapshot(id, file);
        settings.writes = 0;
        int writes = snapshots.writes;

        for (User user : new User[] {DISPATCHER, OPERATOR, null}) {
            when(auth.currentUser()).thenReturn(user);
            Class<? extends FleetOpsException> expected =
                    user == null ? AuthenticationException.class : AccessDeniedException.class;
            assertThrows(expected, () -> service.saveSnapshot("no"));
            assertThrows(expected, () -> service.listSnapshots());
            assertThrows(expected, () -> service.exportSnapshot(id, folder.resolve("y.fleetops")));
            assertThrows(expected, () -> service.restoreSnapshot(id, true));
            assertThrows(expected, () -> service.restoreFromFile(file, true));
        }
        assertEquals(writes, snapshots.writes);
        assertSettingsUnchanged();
        assertFalse(Files.exists(folder.resolve("y.fleetops")));
    }

    // FR-14: the position tolerance is configurable

    @Test
    void theAdministratorSetsThePositionTolerance() {
        service.setPositionToleranceNm(2.50);

        assertEquals("2.5", service.getSetting(TOLERANCE));
        service.setPositionToleranceNm(0);
        assertEquals("0", service.getSetting(TOLERANCE));
        service.setPositionToleranceNm(10);
        assertEquals("10", service.getSetting(TOLERANCE));
    }

    @Test
    void aToleranceOutsideTheAllowedRangeChangesNothing() {
        for (double bad : new double[] {-0.1, 10.01, Double.NaN, Double.POSITIVE_INFINITY}) {
            ValidationException e = assertThrows(ValidationException.class, () -> service.setPositionToleranceNm(bad));
            assertTrue(e.getMessage().contains("from 0 up to 10.0 NM"), e.getMessage());
        }
        assertEquals("0.5", service.getSetting(TOLERANCE));
        assertEquals(0, settings.writes);
    }

    @Test
    void onlyTheAdministratorSetsThePositionTolerance() {
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.setPositionToleranceNm(1));
        }
        assertEquals("0.5", settings.get(TOLERANCE).getValue());
    }
}
