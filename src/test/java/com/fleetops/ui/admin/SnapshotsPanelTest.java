package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.domain.model.User;
import com.fleetops.service.admin.SettingsService;
import com.fleetops.ui.common.Ui;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class SnapshotsPanelTest {

    private static SettingsSnapshot snapshot(int id, String name) {
        SettingsSnapshot s = new SettingsSnapshot(name, new User("ada", "h", "Ada", Role.ADMINISTRATOR), new byte[0]);
        s.setSnapshotId(id);
        return s;
    }

    @Test
    void aSnapshotIsRestoredOnlyAfterConfirmation() throws Exception {
        SettingsService settings = mock(SettingsService.class);
        when(settings.listSnapshots()).thenReturn(List.of(snapshot(7, "Before exercise")));
        AtomicInteger restored = new AtomicInteger();
        SnapshotsPanel[] panel = new SnapshotsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new SnapshotsPanel(settings, restored::incrementAndGet);
            panel[0].reload();
        });
        Ui.waitFor(() -> panel[0].table().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("ada", panel[0].table().getValueAt(0, 1));
            panel[0].table().setRowSelectionInterval(0, 0);
            panel[0].setConfirmer(question -> false);
            panel[0].clickRestore();
        });
        verify(settings, never()).restoreSnapshot(anyInt(), anyBoolean());

        SwingUtilities.invokeAndWait(() -> {
            panel[0].setConfirmer(question -> true);
            panel[0].clickRestore();
        });
        verify(settings, timeout(5000)).restoreSnapshot(7, true);
        Ui.waitFor(() -> restored.get() == 1);
    }

    @Test
    void aSnapshotIsSavedUnderItsNameAndRestoredFromAFile() throws Exception {
        SettingsService settings = mock(SettingsService.class);
        when(settings.listSnapshots()).thenReturn(List.of());
        when(settings.saveSnapshot("Normal")).thenReturn(snapshot(1, "Normal"));
        SnapshotsPanel[] panel = new SnapshotsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new SnapshotsPanel(settings, () -> { });
            panel[0].setSnapshotName("Normal");
            panel[0].saveSnapshot();
        });
        Ui.waitFor(() -> panel[0].statusText().equals("Snapshot \"Normal\" saved."));

        SwingUtilities.invokeAndWait(() -> {
            panel[0].setConfirmer(question -> true);
            panel[0].restoreFrom(Path.of("normal.snapshot"));
        });
        verify(settings, timeout(5000)).restoreFromFile(Path.of("normal.snapshot"), true);
        verify(settings, never()).restoreSnapshot(anyInt(), any(Boolean.class));
    }

    @Test
    void anExportGetsTheSnapshotExtension() {
        assertEquals(Path.of("dir", "a.snapshot"), SnapshotsPanel.withExtension(Path.of("dir", "a")));
        assertEquals(Path.of("dir", "a.bin"), SnapshotsPanel.withExtension(Path.of("dir", "a.bin")));
    }
}
