package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.User;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AuditTextTest {

    private static AuditLog entry(String action, String oldValue, String newValue) {
        AuditLog entry = new AuditLog(new User("dina", "h", "Dina Lee", Role.DISPATCHER), AuditEntityType.VOYAGE, 7, action,
                oldValue, newValue);
        entry.setLoggedAt(LocalDateTime.of(2026, 11, 20, 10, 5, 3));
        return entry;
    }

    @Test
    void anEntryIsWrittenInWords() {
        AuditLog entry = entry("ROLE_CHANGE", "NO_ROUTE", "OVERRIDDEN");

        assertEquals("2026-11-20 10:05:03", AuditText.time(entry));
        assertEquals("Dina Lee (dina)", AuditText.user(entry));
        assertEquals("Voyage #7", AuditText.record(entry));
        assertEquals("Role change", AuditText.action(entry));
        assertEquals("NO_ROUTE", AuditText.value(entry.getOldValue()));
    }

    @Test
    void missingPartsAreShownAsADash() {
        AuditLog entry = entry("OVERRIDE", null, "  ");
        entry.setLoggedAt(null);

        assertEquals("-", AuditText.time(entry));
        assertEquals("-", AuditText.value(entry.getOldValue()));
        assertEquals("-", AuditText.value(entry.getNewValue()));
    }

    @Test
    void theFilterNamesAllRecordsOrOneKind() {
        assertEquals("All records", AuditText.kind(null));
        assertEquals("Restricted area", AuditText.kind(AuditEntityType.RESTRICTED_AREA));
    }
}
