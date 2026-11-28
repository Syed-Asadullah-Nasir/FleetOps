package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.SettingsData;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.auth.AuthService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The audit entries that {@link SettingsService} writes for snapshot restores (NFR-13, NFR-07). */
@Tag("unit")
class SettingsServiceAuditTest {

    private static final String TOLERANCE = "position.tolerance.nm";
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 11, 16, 9, 0);

    private static final User ADMIN = saved(new User("ada", "h", "Ada Admin", Role.ADMINISTRATOR), 1);
    private static final User DISPATCHER = saved(new User("dina", "h", "Dina", Role.DISPATCHER), 2);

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
        settings.saveRule(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.WARNING, ADMIN));
        settings.writes = 0;
    }

    private int storeSnapshot(String name, Map<String, String> values) {
        SettingsSnapshot snapshot = new SettingsSnapshot(name, ADMIN,
                SerialCodec.toBytes(new SettingsData(name, TIME, values, List.of())));
        snapshots.saveSnapshot(snapshot);
        return snapshot.getSnapshotId();
    }

    @Test
    void restoringAStoredSnapshotRecordsItsIdAndName() {
        int id = storeSnapshot("Before the trip", Map.of(TOLERANCE, "2"));

        service.restoreSnapshot(id, true);

        verify(audit).record(ADMIN, AuditEntityType.SETTINGS_SNAPSHOT, id, "RESTORE", null, "Before the trip");
        assertEquals("2", settings.value(TOLERANCE));
    }

    @Test
    void restoringFromAFileRecordsIdZeroAndTheNameInTheFile(@TempDir Path folder) {
        Path file = folder.resolve("settings.fleetops");
        service.exportSnapshot(storeSnapshot("From the file", Map.of(TOLERANCE, "3")), file);

        service.restoreFromFile(file, true);

        verify(audit).record(ADMIN, AuditEntityType.SETTINGS_SNAPSHOT, SettingsService.FILE_SNAPSHOT_ID,
                "RESTORE_FILE", null, "From the file");
        assertEquals("3", settings.value(TOLERANCE));
    }

    @Test
    void anUnconfirmedRestoreRecordsNothing() {
        int id = storeSnapshot("kept", Map.of(TOLERANCE, "2"));

        assertThrows(ValidationException.class, () -> service.restoreSnapshot(id, false));

        verifyNoInteractions(audit);
    }

    @Test
    void aRejectedRestoreRecordsNothing(@TempDir Path folder) throws IOException {
        int bad = storeSnapshot("bad value", Map.of(TOLERANCE, "99"));
        Path garbage = folder.resolve("garbage.fleetops");
        Files.write(garbage, "not a snapshot".getBytes(StandardCharsets.UTF_8));

        assertThrows(ValidationException.class, () -> service.restoreSnapshot(bad, true));
        assertThrows(ValidationException.class, () -> service.restoreSnapshot(404, true));
        assertThrows(FleetOpsException.class, () -> service.restoreFromFile(garbage, true));
        assertThrows(FleetOpsException.class, () -> service.restoreFromFile(folder.resolve("missing"), true));

        verifyNoInteractions(audit);
    }

    @Test
    void aNonAdministratorIsRefusedAndNothingIsRecorded(@TempDir Path folder) {
        int id = storeSnapshot("kept", Map.of(TOLERANCE, "2"));
        Path file = folder.resolve("x.fleetops");
        service.exportSnapshot(id, file);
        when(auth.currentUser()).thenReturn(DISPATCHER);

        assertThrows(AccessDeniedException.class, () -> service.restoreSnapshot(id, true));
        assertThrows(AccessDeniedException.class, () -> service.restoreFromFile(file, true));

        verifyNoInteractions(audit);
        assertEquals("0.5", settings.value(TOLERANCE));
    }

    @Test
    void aFailureWhileApplyingRecordsNothing() {
        settings.beforeRuleSave = rule -> {
            throw new FleetOpsException("The alert rule could not be saved because of a database problem.");
        };
        SettingsData withRule = new SettingsData("fails", TIME, Map.of(TOLERANCE, "2"),
                List.of(new SettingsData.RuleEntry("LOW_FUEL", false, "CRITICAL", null)));
        SettingsSnapshot snapshot = new SettingsSnapshot("fails", ADMIN, SerialCodec.toBytes(withRule));
        snapshots.saveSnapshot(snapshot);

        assertThrows(FleetOpsException.class, () -> service.restoreSnapshot(snapshot.getSnapshotId(), true));

        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
        assertEquals("0.5", settings.value(TOLERANCE));
    }

    @Test
    void ifTheAuditEntryCannotBeWrittenTheRestoreIsUndone() {
        int id = storeSnapshot("needs a log", Map.of(TOLERANCE, "2"));
        doThrow(new FleetOpsException("The audit entry could not be saved because of a database problem."))
                .when(audit).record(any(), any(), anyInt(), anyString(), any(), any());

        assertThrows(FleetOpsException.class, () -> service.restoreSnapshot(id, true));

        assertEquals("0.5", settings.value(TOLERANCE), "the settings written before the failure are undone");
    }

    @Test
    void savingAndExportingASnapshotChangeNoLiveSettingsAndRecordNothing(@TempDir Path folder) {
        SettingsSnapshot snapshot = service.saveSnapshot("just a copy");
        service.exportSnapshot(snapshot.getSnapshotId(), folder.resolve("copy.fleetops"));
        service.listSnapshots();

        verifyNoInteractions(audit);
    }

    @Test
    void theAuditServiceIsRequired() {
        assertThrows(NullPointerException.class,
                () -> new SettingsService(settings, snapshots, settings.unitOfWork(), auth, null));
    }
}
