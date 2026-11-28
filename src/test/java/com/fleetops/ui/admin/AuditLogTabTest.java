package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.User;
import com.fleetops.service.admin.AuditService;
import com.fleetops.ui.common.Ui;
import java.time.LocalDateTime;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class AuditLogTabTest {

    private static AuditLog entry(AuditEntityType type, int id, String action) {
        AuditLog entry = new AuditLog(new User("ada", "h", "Ada", Role.ADMINISTRATOR), type, id, action, "OLD", "NEW");
        entry.setLoggedAt(LocalDateTime.of(2026, 11, 20, 10, 0));
        return entry;
    }

    @Test
    void selectingTheTabLoadsTheNewestEntriesAndAFilterLoadsOneKind() throws Exception {
        AuditService audit = mock(AuditService.class);
        when(audit.recent(null, 250)).thenReturn(List.of(entry(AuditEntityType.VOYAGE, 7, "OVERRIDE"),
                entry(AuditEntityType.USER, 2, "ROLE_CHANGE")));
        when(audit.recent(AuditEntityType.USER, 250)).thenReturn(List.of(entry(AuditEntityType.USER, 2, "ROLE_CHANGE")));
        AuditLogTab[] tab = new AuditLogTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new AuditLogTab(audit);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Voyage #7", tab[0].table().getValueAt(0, 2));
            assertEquals("Override", tab[0].table().getValueAt(0, 3));
            assertEquals("2 entries", tab[0].summaryText());
            tab[0].chooseKind(AuditEntityType.USER);
        });
        verify(audit, timeout(2000)).recent(AuditEntityType.USER, 250);
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> assertEquals("1 entry", tab[0].summaryText()));
    }
}
