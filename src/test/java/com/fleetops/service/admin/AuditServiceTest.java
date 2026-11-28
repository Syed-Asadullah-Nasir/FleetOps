package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.repository.AuditLogRepository;
import com.fleetops.service.auth.AuthService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
class AuditServiceTest {

    private static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    private static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);

    private AuditLogRepository log;
    private AuthService auth;
    private AuditService service;

    @BeforeEach
    void setUp() {
        log = mock(AuditLogRepository.class);
        auth = mock(AuthService.class);
        service = new AuditService(log, auth);
        when(auth.currentUser()).thenReturn(ADMIN);
    }

    private AuditLog saved() {
        ArgumentCaptor<AuditLog> entry = ArgumentCaptor.forClass(AuditLog.class);
        verify(log).save(entry.capture());
        return entry.getValue();
    }

    @Test
    void recordStoresUserTypeIdActionAndTime() {
        service.record(DISPATCHER, AuditEntityType.VOYAGE, 7, " OVERRIDE ");

        AuditLog entry = saved();
        assertSame(DISPATCHER, entry.getUser());
        assertEquals(AuditEntityType.VOYAGE, entry.getEntityType());
        assertEquals(7, entry.getEntityId());
        assertEquals("OVERRIDE", entry.getAction());
        assertNull(entry.getOldValue());
        assertNull(entry.getNewValue());
        assertNotNull(entry.getLoggedAt());
    }

    @Test
    void recordKeepsOldAndNewValues() {
        service.record(DISPATCHER, AuditEntityType.VOYAGE, 7, "OVERRIDE", "NO_ROUTE", "OVERRIDDEN");

        AuditLog entry = saved();
        assertEquals("NO_ROUTE", entry.getOldValue());
        assertEquals("OVERRIDDEN", entry.getNewValue());
    }

    @Test
    void textLongerThanTheColumnsIsCut() {
        service.record(DISPATCHER, AuditEntityType.VOYAGE, 7, "A".repeat(50), "o".repeat(70), "n".repeat(61));

        AuditLog entry = saved();
        assertEquals(AuditService.MAX_ACTION_LENGTH, entry.getAction().length());
        assertEquals(AuditService.MAX_VALUE_LENGTH, entry.getOldValue().length());
        assertEquals(AuditService.MAX_VALUE_LENGTH, entry.getNewValue().length());
    }

    @Test
    void recordNeedsUserTypeAndAction() {
        assertThrows(NullPointerException.class, () -> service.record(null, AuditEntityType.VOYAGE, 1, "X"));
        assertThrows(NullPointerException.class, () -> service.record(ADMIN, null, 1, "X"));
        assertThrows(NullPointerException.class, () -> service.record(ADMIN, AuditEntityType.VOYAGE, 1, null));
        assertThrows(IllegalArgumentException.class, () -> service.record(ADMIN, AuditEntityType.VOYAGE, 1, "  "));
        verify(log, never()).save(any());
    }

    @Test
    void theAdministratorReadsTheHistoryOfARecord() {
        List<AuditLog> entries = List.of(new AuditLog(DISPATCHER, AuditEntityType.VOYAGE, 7, "OVERRIDE", null, null));
        when(log.findByEntity(AuditEntityType.VOYAGE, 7)).thenReturn(entries);

        assertSame(entries, service.history(AuditEntityType.VOYAGE, 7));
    }

    @Test
    void onlyTheAdministratorReadsTheHistory() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertThrows(AccessDeniedException.class, () -> service.history(AuditEntityType.VOYAGE, 7));

        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.history(AuditEntityType.VOYAGE, 7));
    }

    @Test
    void theAdministratorListsTheNewestEntriesAndTheLimitIsCapped() {
        List<AuditLog> entries = List.of(new AuditLog(DISPATCHER, AuditEntityType.VOYAGE, 7, "OVERRIDE", null, null));
        when(log.findRecent(AuditEntityType.VOYAGE, 50)).thenReturn(entries);
        when(log.findRecent(null, AuditService.MAX_LISTED)).thenReturn(List.of());

        assertSame(entries, service.recent(AuditEntityType.VOYAGE, 50));
        assertEquals(List.of(), service.recent(null, 1_000_000));
        verify(log).findRecent(null, AuditService.MAX_LISTED);
        assertThrows(IllegalArgumentException.class, () -> service.recent(null, 0));
    }

    @Test
    void onlyTheAdministratorListsTheEntries() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        assertThrows(AccessDeniedException.class, () -> service.recent(null, 10));

        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.recent(null, 10));
        verify(log, never()).findRecent(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void nullConstructorArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> new AuditService(null, auth));
        assertThrows(NullPointerException.class, () -> new AuditService(log, null));
    }
}
