package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.User;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEventType;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Raising and listing alerts and the alert rules (FR-38 to FR-41, FR-43, FR-44). */
@Tag("unit")
class AlertServiceRaiseTest extends AlertServiceFixture {

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    // --- raise (FR-38, FR-39, FR-43) -----------------------------------------------------------------

    @Test
    void aRaisedAlertIsStoredOpenAndAnnounced() {
        Alert alert = alert(AlertType.LOW_FUEL);
        alert.setVoyage(voyage);

        Alert saved = raised(alert);

        assertSame(alert, saved);
        assertEquals(AlertStatus.OPEN, saved.getStatus());
        assertSame(vessel, saved.getVessel());
        assertSame(voyage, saved.getVoyage());
        assertTrue(saved.getCreatedAt() != null);
        assertEquals(1, published.size());
        assertEquals(FleetEventType.ALERT_RAISED, published.get(0).getType());
        assertSame(saved, published.get(0).getPayload());
    }

    @Test
    void withoutRulesTheDefaultSeveritiesApply() {
        assertEquals(AlertSeverity.CRITICAL, raised(alert(AlertType.NO_ROUTE)).getSeverity());
        assertEquals(AlertSeverity.CRITICAL, raised(alert(AlertType.VESSEL_IN_RESTRICTED_AREA)).getSeverity());
        assertEquals(AlertSeverity.CRITICAL, raised(alert(AlertType.HELP_REQUEST_REMINDER)).getSeverity());
        assertEquals(AlertSeverity.WARNING, raised(alert(AlertType.LOW_FUEL)).getSeverity());
        assertEquals(AlertSeverity.WARNING, raised(alert(AlertType.APPROACHING_RESTRICTED_AREA)).getSeverity());
        assertEquals(AlertSeverity.WARNING, raised(alert(AlertType.RESTRICTED_AREA_CONFLICT)).getSeverity());
        assertEquals(AlertSeverity.WARNING, raised(alert(AlertType.INCIDENT)).getSeverity());
        assertEquals(AlertSeverity.WARNING, raised(alert(AlertType.HELP_REQUEST)).getSeverity());
    }

    @Test
    void theSeverityComesFromTheRule() {
        storedRules.add(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.CRITICAL, ADMIN));

        assertEquals(AlertSeverity.CRITICAL, raised(alert(AlertType.LOW_FUEL)).getSeverity());
    }

    @Test
    void aDisabledTypeIsNotRaised() {
        storedRules.add(new AlertRule(AlertType.LOW_FUEL, null, false, AlertSeverity.WARNING, ADMIN));

        assertTrue(service.raise(alert(AlertType.LOW_FUEL)).isEmpty());
        verify(alertRepository, never()).save(any());
        assertTrue(published.isEmpty());
    }

    @Test
    void theMessageIsTrimmedAndCutToTheColumn() {
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "  " + "x".repeat(300), vessel);

        assertEquals(AlertService.MAX_TEXT_LENGTH, raised(alert).getMessage().length());
    }

    @Test
    void anAlertNeedsTypeMessageAndVessel() {
        assertThrows(IllegalArgumentException.class, () -> service.raise(new Alert(null, AlertSeverity.WARNING, "m", vessel)));
        assertThrows(IllegalArgumentException.class, () -> service.raise(new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, " ", vessel)));
        assertThrows(IllegalArgumentException.class, () -> service.raise(new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "m", null)));
        assertThrows(NullPointerException.class, () -> service.raise(null));
    }

    @Test
    void anyLoggedInUserMayRaiseButNobodyElse() {
        when(auth.currentUser()).thenReturn(OPERATOR);
        assertTrue(service.raise(alert(AlertType.INCIDENT)).isPresent());

        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.raise(alert(AlertType.HELP_REQUEST)));
    }

    // --- no duplicates (FR-44) -----------------------------------------------------------------------

    @Test
    void anOpenAlertForTheSameConditionIsNotRaisedAgain() {
        Alert first = alert(AlertType.VESSEL_IN_RESTRICTED_AREA);
        first.setRestrictedArea(zone);
        raised(first);
        Alert again = alert(AlertType.VESSEL_IN_RESTRICTED_AREA);
        again.setRestrictedArea(zone);

        assertTrue(service.raise(again).isEmpty());
        assertEquals(1, storedAlerts.size());
        assertEquals(1, published.size());
    }

    @Test
    void anAcknowledgedAlertAlsoCountsAsOpen() {
        raised(alert(AlertType.LOW_FUEL)).acknowledge(DISPATCHER);

        assertTrue(service.raise(alert(AlertType.LOW_FUEL)).isEmpty());
    }

    @Test
    void afterResolvingTheConditionCanBeRaisedAgain() {
        raised(alert(AlertType.LOW_FUEL)).resolve(DISPATCHER, null);

        assertTrue(service.raise(alert(AlertType.LOW_FUEL)).isPresent());
    }

    @Test
    void everyIncidentAndHelpRequestGetsItsOwnAlertEvenWhileAnotherIsOpen() {
        assertTrue(service.raise(new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "Incident #1 (MECHANICAL, HIGH)", vessel)).isPresent());
        assertTrue(service.raise(new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "Incident #2 (MEDICAL, LOW)", vessel)).isPresent());
        assertTrue(service.raise(new Alert(AlertType.HELP_REQUEST, AlertSeverity.WARNING, "Help request #1 (TOWING)", vessel)).isPresent());
        assertTrue(service.raise(new Alert(AlertType.HELP_REQUEST, AlertSeverity.WARNING, "Help request #2 (ESCORT)", vessel)).isPresent());

        assertEquals(4, storedAlerts.size());
    }

    @Test
    void theSameIncidentIsNotAnnouncedTwiceWhileItsAlertIsOpen() {
        assertTrue(service.raise(new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "Incident #1 (MECHANICAL, HIGH)", vessel)).isPresent());

        assertTrue(service.raise(new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "  Incident #1 (MECHANICAL, HIGH)  ", vessel)).isEmpty());
        assertEquals(1, storedAlerts.size());
    }

    // --- critical alerts (FR-78) and announcing after the commit ------------------------------------

    @Test
    void raiseCriticalIsAlwaysCriticalWhateverTheRuleSays() {
        storedRules.add(new AlertRule(AlertType.LOW_FUEL, null, true, AlertSeverity.INFORMATION, ADMIN));

        Alert saved = service.raiseCritical(alert(AlertType.LOW_FUEL)).orElseThrow();

        assertEquals(AlertSeverity.CRITICAL, saved.getSeverity());
        assertEquals(AlertStatus.OPEN, saved.getStatus());
        assertEquals(1, published.size());
    }

    @Test
    void raiseCriticalStillRespectsADisabledRule() {
        storedRules.add(new AlertRule(AlertType.LOW_FUEL, null, false, AlertSeverity.WARNING, ADMIN));

        assertTrue(service.raiseCritical(alert(AlertType.LOW_FUEL)).isEmpty());
        assertTrue(storedAlerts.isEmpty());
    }

    @Test
    void anOpenWarningDoesNotHideACriticalAlertOfTheSameType() {
        Alert warning = alert(AlertType.LOW_FUEL);
        warning.setVoyage(voyage);
        raised(warning);
        Alert critical = alert(AlertType.LOW_FUEL);
        critical.setVoyage(voyage);

        assertTrue(service.raiseCritical(critical).isPresent());
        Alert again = alert(AlertType.LOW_FUEL);
        again.setVoyage(voyage);
        assertTrue(service.raiseCritical(again).isEmpty(), "but the same critical alert is not raised twice");
        assertEquals(2, storedAlerts.size());
    }

    @Test
    void anAlertIsAnnouncedOnlyWhenTheTransactionCommits() {
        List<Runnable> waitingForCommit = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(call -> waitingForCommit.add(call.getArgument(0))).when(work).afterCommit(any());

        Alert saved = raised(alert(AlertType.NO_ROUTE));

        assertTrue(published.isEmpty(), "nothing is announced before the commit");
        waitingForCommit.forEach(Runnable::run);
        assertEquals(1, published.size());
        assertSame(saved, published.get(0).getPayload());
    }

    @Test
    void otherVoyagesAreasTypesAndVesselsAreDifferentConditions() {
        raised(alert(AlertType.RESTRICTED_AREA_CONFLICT));

        Alert withVoyage = alert(AlertType.RESTRICTED_AREA_CONFLICT);
        withVoyage.setVoyage(voyage);
        Alert withArea = alert(AlertType.RESTRICTED_AREA_CONFLICT);
        withArea.setRestrictedArea(zone);
        Alert otherShip = new Alert(AlertType.RESTRICTED_AREA_CONFLICT, AlertSeverity.WARNING, "m", otherVessel);

        assertTrue(service.raise(withVoyage).isPresent());
        assertTrue(service.raise(withArea).isPresent());
        assertTrue(service.raise(alert(AlertType.LOW_FUEL)).isPresent());
        assertTrue(service.raise(otherShip).isPresent());
    }

    // --- listing (FR-41) -----------------------------------------------------------------------------

    @Test
    void activeAlertsAreSortedBySeverityThenNewestFirst() {
        Alert oldWarning = raised(alert(AlertType.LOW_FUEL));
        oldWarning.setCreatedAt(LocalDateTime.of(2026, 1, 1, 8, 0));
        Alert newWarning = raised(alert(AlertType.APPROACHING_RESTRICTED_AREA));
        newWarning.setCreatedAt(LocalDateTime.of(2026, 1, 2, 8, 0));
        Alert critical = raised(alert(AlertType.NO_ROUTE));
        critical.setCreatedAt(LocalDateTime.of(2025, 1, 1, 8, 0));

        assertEquals(List.of(critical, newWarning, oldWarning), service.listAlerts(null, null, null, null));
    }

    @Test
    void resolvedAlertsAreOnlyListedWhenAskedFor() {
        Alert open = raised(alert(AlertType.LOW_FUEL));
        Alert done = raised(alert(AlertType.NO_ROUTE));
        done.resolve(DISPATCHER, null);

        assertEquals(List.of(open), service.listAlerts(null, null, null, null));
        assertEquals(List.of(done), service.listAlerts(null, null, null, AlertStatus.RESOLVED));
    }

    @Test
    void alertsCanBeFilteredByTypeSeverityVesselAndStatus() {
        Alert fuel = raised(alert(AlertType.LOW_FUEL));
        Alert noRoute = raised(alert(AlertType.NO_ROUTE));
        Alert other = raised(new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "m", otherVessel));
        noRoute.acknowledge(DISPATCHER);

        assertEquals(List.of(other, fuel).size(), service.listAlerts(AlertType.LOW_FUEL, null, null, null).size());
        assertEquals(List.of(noRoute), service.listAlerts(null, AlertSeverity.CRITICAL, null, null));
        assertEquals(List.of(other), service.listAlerts(null, null, otherVessel.getVesselId(), null));
        assertEquals(List.of(noRoute), service.listAlerts(null, null, null, AlertStatus.ACKNOWLEDGED));
        assertEquals(List.of(fuel), service.listAlerts(AlertType.LOW_FUEL, null, vessel.getVesselId(), AlertStatus.OPEN));
    }

    @Test
    void onlyDispatchersListAlerts() {
        for (User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.listAlerts(null, null, null, null));
        }
    }

    // --- rules (FR-40) -------------------------------------------------------------------------------

    @Test
    void everyTypeHasARuleWithTheDefaultsUntilOneIsStored() {
        when(auth.currentUser()).thenReturn(ADMIN);

        List<AlertRule> rules = service.listRules();

        assertEquals(AlertType.values().length, rules.size());
        assertTrue(rules.stream().allMatch(AlertRule::isEnabled));
        AlertRule approach = rules.stream().filter(r -> r.getAlertType() == AlertType.APPROACHING_RESTRICTED_AREA).findFirst().orElseThrow();
        assertEquals(AlertService.DEFAULT_APPROACH_NM, approach.getThreshold());
        AlertRule reminder = rules.stream().filter(r -> r.getAlertType() == AlertType.HELP_REQUEST_REMINDER).findFirst().orElseThrow();
        assertEquals(AlertService.DEFAULT_REMINDER_MINUTES, reminder.getThreshold());
        assertEquals(AlertSeverity.CRITICAL, reminder.getSeverity());
    }

    @Test
    void theAdministratorSetsEnabledSeverityAndApproachDistance() {
        when(auth.currentUser()).thenReturn(ADMIN);

        service.updateRule(AlertType.APPROACHING_RESTRICTED_AREA, false, AlertSeverity.CRITICAL, 12.5);

        AlertRule stored = storedRules.get(0);
        assertEquals(AlertType.APPROACHING_RESTRICTED_AREA, stored.getAlertType());
        assertTrue(!stored.isEnabled());
        assertEquals(AlertSeverity.CRITICAL, stored.getSeverity());
        assertEquals(12.5, stored.getThreshold());
        assertSame(ADMIN, stored.getUpdatedBy());
        assertEquals(12.5, service.approachDistanceNm());
    }

    @Test
    void changingARuleAgainUpdatesTheStoredRule() {
        when(auth.currentUser()).thenReturn(ADMIN);
        service.updateRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.CRITICAL, 30.0);

        service.updateRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.WARNING, 45.0);

        assertEquals(1, storedRules.size());
        assertEquals(45.0, service.reminderMinutes());
        assertEquals(AlertSeverity.WARNING, storedRules.get(0).getSeverity());
    }

    @Test
    void typesWithoutAThresholdIgnoreOne() {
        when(auth.currentUser()).thenReturn(ADMIN);

        service.updateRule(AlertType.LOW_FUEL, true, AlertSeverity.CRITICAL, 99.0);

        assertEquals(null, storedRules.get(0).getThreshold());
    }

    @Test
    void aStoredRuleWithoutThresholdUsesTheDefaultOne() {
        storedRules.add(new AlertRule(AlertType.APPROACHING_RESTRICTED_AREA, null, true, AlertSeverity.WARNING, ADMIN));

        assertEquals(AlertService.DEFAULT_APPROACH_NM, service.approachDistanceNm());
        assertEquals(AlertService.DEFAULT_REMINDER_MINUTES, service.reminderMinutes());
    }

    @Test
    void invalidRulesAreRejected() {
        when(auth.currentUser()).thenReturn(ADMIN);

        assertField("type", () -> service.updateRule(null, true, AlertSeverity.WARNING, null));
        assertField("severity", () -> service.updateRule(AlertType.LOW_FUEL, true, null, null));
        assertField("threshold", () -> service.updateRule(AlertType.APPROACHING_RESTRICTED_AREA, true, AlertSeverity.WARNING, 0.0));
        assertField("threshold", () -> service.updateRule(AlertType.APPROACHING_RESTRICTED_AREA, true, AlertSeverity.WARNING, 501.0));
        assertField("threshold", () -> service.updateRule(AlertType.APPROACHING_RESTRICTED_AREA, true, AlertSeverity.WARNING, Double.NaN));
        assertField("threshold", () -> service.updateRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.WARNING, 0.5));
        assertField("threshold", () -> service.updateRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.WARNING, 1441.0));
        assertTrue(storedRules.isEmpty());
    }

    @Test
    void onlyTheAdministratorManagesRules() {
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.listRules());
            assertThrows(AccessDeniedException.class, () -> service.updateRule(AlertType.LOW_FUEL, false, AlertSeverity.WARNING, null));
        }
        assertTrue(storedRules.isEmpty());
    }

    @Test
    void readingTheThresholdsNeedsALogin() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.approachDistanceNm());
        assertThrows(AuthenticationException.class, () -> service.reminderMinutes());
    }
}
