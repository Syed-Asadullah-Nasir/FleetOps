package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Acknowledging, resolving and auto-resolving alerts (FR-42, FR-81, FR-83, NFR-13). */
@Tag("unit")
class AlertServiceHandleTest extends AlertServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    private void assertNoAudit() {
        verify(audit, never()).record(any(), any(), anyInt(), anyString(), any(), any());
    }

    // --- acknowledge (FR-42) -------------------------------------------------------------------------

    @Test
    void acknowledgingRecordsWhoWhenAndTheComment() {
        Alert alert = raised(alert(AlertType.LOW_FUEL));
        published.clear();

        service.acknowledge(alert.getAlertId(), alert.getVersion(), " Calling the vessel ");

        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());
        assertSame(DISPATCHER, alert.getHandledBy());
        assertTrue(alert.getHandledAt() != null);
        assertEquals("Acknowledged: Calling the vessel", alert.getResolutionNote());
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "ACKNOWLEDGE", "OPEN", "ACKNOWLEDGED");
        assertEquals(1, published.size());
        assertEquals(FleetEventType.ALERT_RAISED, published.get(0).getType());
        assertSame(alert, published.get(0).getPayload());
    }

    @Test
    void theCommentIsOptional() {
        Alert alert = raised(alert(AlertType.LOW_FUEL));

        service.acknowledge(alert.getAlertId(), alert.getVersion(), "  ");

        assertNull(alert.getResolutionNote());
        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());
    }

    @Test
    void onlyAnOpenAlertCanBeAcknowledged() {
        Alert alert = raised(alert(AlertType.LOW_FUEL));
        service.acknowledge(alert.getAlertId(), alert.getVersion(), null);

        assertField("status", () -> service.acknowledge(alert.getAlertId(), alert.getVersion(), null));
        service.resolve(alert.getAlertId(), alert.getVersion(), null);
        assertField("status", () -> service.acknowledge(alert.getAlertId(), alert.getVersion(), null));
    }

    // --- resolve (FR-42) -----------------------------------------------------------------------------

    @Test
    void anOpenAlertCanBeResolvedDirectly() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));

        service.resolve(alert.getAlertId(), alert.getVersion(), "Voyage held");

        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertSame(DISPATCHER, alert.getHandledBy());
        assertEquals("Resolved: Voyage held", alert.getResolutionNote());
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "RESOLVE", "OPEN", "RESOLVED");
        assertTrue(storedAlerts.contains(alert), "kept in the history");
    }

    @Test
    void bothCommentsAreKeptAfterAcknowledgingAndResolving() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        service.acknowledge(alert.getAlertId(), alert.getVersion(), "Looking at it");

        service.resolve(alert.getAlertId(), alert.getVersion(), "Diverted to Doha");

        assertEquals("Acknowledged: Looking at it; Resolved: Diverted to Doha", alert.getResolutionNote());
        verify(audit).record(DISPATCHER, AuditEntityType.ALERT, alert.getAlertId(), "RESOLVE", "ACKNOWLEDGED", "RESOLVED");
    }

    @Test
    void aLongNoteIsCutToTheColumn() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        service.acknowledge(alert.getAlertId(), alert.getVersion(), "a".repeat(200));

        service.resolve(alert.getAlertId(), alert.getVersion(), "b".repeat(200));

        assertEquals(AlertService.MAX_TEXT_LENGTH, alert.getResolutionNote().length());
    }

    @Test
    void aResolvedAlertCannotBeResolvedAgain() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        service.resolve(alert.getAlertId(), alert.getVersion(), null);

        assertField("status", () -> service.resolve(alert.getAlertId(), alert.getVersion(), null));
    }

    // --- optimistic locking (FR-83) ------------------------------------------------------------------

    @Test
    void aStaleCopyIsRejectedAndTheOtherChangeStands() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        int seenByBoth = alert.getVersion();
        service.acknowledge(alert.getAlertId(), seenByBoth, "First dispatcher");

        assertThrows(ConcurrentUpdateException.class, () -> service.resolve(alert.getAlertId(), seenByBoth, "Second"));
        assertThrows(ConcurrentUpdateException.class, () -> service.acknowledge(alert.getAlertId(), seenByBoth, "Second"));
        assertEquals(AlertStatus.ACKNOWLEDGED, alert.getStatus());
        assertEquals("Acknowledged: First dispatcher", alert.getResolutionNote());
    }

    // --- input and roles -----------------------------------------------------------------------------

    @Test
    void invalidInputIsRejected() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));

        assertField("comment", () -> service.acknowledge(alert.getAlertId(), alert.getVersion(), "x".repeat(256)));
        assertField("comment", () -> service.resolve(alert.getAlertId(), alert.getVersion(), "x".repeat(256)));
        assertField("alertId", () -> service.acknowledge(99, 0, null));
        assertField("alertId", () -> service.resolve(99, 0, null));
        assertEquals(AlertStatus.OPEN, alert.getStatus());
        assertNoAudit();
    }

    @Test
    void onlyDispatchersHandleAlerts() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        for (User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.acknowledge(alert.getAlertId(), alert.getVersion(), null));
            assertThrows(AccessDeniedException.class, () -> service.resolve(alert.getAlertId(), alert.getVersion(), null));
        }
        assertEquals(AlertStatus.OPEN, alert.getStatus());
        assertNoAudit();
    }

    // --- auto-resolve (FR-81) ------------------------------------------------------------------------

    @Test
    void alertsWhoseConditionIsGoneAreResolvedWithTheNoteAndKept() {
        Alert noRoute = raised(alert(AlertType.NO_ROUTE));
        Alert fuel = raised(alert(AlertType.LOW_FUEL));
        published.clear();

        List<Alert> resolved = service.autoResolve(vessel, a -> a.getType() == AlertType.NO_ROUTE);

        assertEquals(List.of(noRoute), resolved);
        assertEquals(AlertStatus.RESOLVED, noRoute.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, noRoute.getResolutionNote());
        assertNull(noRoute.getHandledBy(), "resolved by the system, not by a user");
        assertTrue(noRoute.getHandledAt() != null);
        assertEquals(AlertStatus.OPEN, fuel.getStatus());
        assertTrue(storedAlerts.contains(noRoute));
        assertEquals(1, published.size());
        assertNoAudit();
    }

    @Test
    void anAcknowledgedAlertKeepsItsCommentWhenAutoResolved() {
        Alert alert = raised(alert(AlertType.NO_ROUTE));
        service.acknowledge(alert.getAlertId(), alert.getVersion(), "Watching");

        service.autoResolve(vessel, a -> true);

        assertEquals("Acknowledged: Watching; auto-resolved", alert.getResolutionNote());
        assertSame(DISPATCHER, alert.getHandledBy());
    }

    @Test
    void onlyTheGivenVesselsOpenAlertsAreConsidered() {
        Alert mine = raised(alert(AlertType.NO_ROUTE));
        Alert theirs = raised(new Alert(AlertType.NO_ROUTE, AlertSeverity.CRITICAL, "m", otherVessel));
        Alert done = raised(alert(AlertType.LOW_FUEL));
        done.resolve(DISPATCHER, "by hand");

        List<Alert> resolved = service.autoResolve(vessel, a -> true);

        assertEquals(List.of(mine), resolved);
        assertEquals(AlertStatus.OPEN, theirs.getStatus());
        assertEquals("by hand", done.getResolutionNote());
    }

    @Test
    void anAlertChangedAtTheSameTimeIsSkipped() {
        raised(alert(AlertType.NO_ROUTE));
        when(alertRepository.save(any(Alert.class))).thenThrow(new ConcurrentUpdateException("alert"));

        assertDoesNotThrow(() -> assertTrue(service.autoResolve(vessel, a -> true).isEmpty()));
    }

    @Test
    void autoResolveNeedsALogin() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.autoResolve(vessel, a -> true));
        assertThrows(NullPointerException.class, () -> {
            when(auth.currentUser()).thenReturn(DISPATCHER);
            service.autoResolve(null, a -> true);
        });
    }
}
