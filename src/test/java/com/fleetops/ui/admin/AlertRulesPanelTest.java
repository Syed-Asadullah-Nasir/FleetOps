package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.service.alert.AlertService;
import com.fleetops.ui.common.Ui;
import java.util.Arrays;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class AlertRulesPanelTest {

    private static List<AlertRule> defaults() {
        return Arrays.stream(AlertType.values()).map(type -> new AlertRule(type,
                threshold(type),
                true, AlertSeverity.WARNING, null)).toList();
    }

    private static Double threshold(AlertType type) {
        return switch (type) {
            case APPROACHING_RESTRICTED_AREA -> 5.0;
            case HELP_REQUEST_REMINDER -> 15.0;
            default -> null;
        };
    }

    @Test
    void onlyTheChangedRulesAreSaved() throws Exception {
        AlertService alerts = mock(AlertService.class);
        when(alerts.listRules()).thenReturn(defaults());
        AlertRulesPanel[] panel = new AlertRulesPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new AlertRulesPanel(alerts);
            panel[0].reload();
        });
        Ui.waitFor(() -> panel[0].isLoaded());

        SwingUtilities.invokeAndWait(() -> {
            panel[0].setRule(AlertType.LOW_FUEL, false, AlertSeverity.CRITICAL, null);
            panel[0].setRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.WARNING, "30");
            panel[0].clickSave();
        });

        verify(alerts, timeout(5000)).updateRule(AlertType.LOW_FUEL, false, AlertSeverity.CRITICAL, null);
        verify(alerts, timeout(5000)).updateRule(AlertType.HELP_REQUEST_REMINDER, true, AlertSeverity.WARNING, 30.0);
        Ui.waitFor(() -> panel[0].statusText().equals("2 alert rules saved."));
        verify(alerts, never()).updateRule(eq(AlertType.INCIDENT), anyBoolean(), any(), any());
    }

    @Test
    void onlyTheApproachAndReminderRulesHaveAThreshold() {
        assertEquals("NM (approach distance)", AlertRulesPanel.unit(AlertType.APPROACHING_RESTRICTED_AREA));
        assertEquals("minutes (reminder time)", AlertRulesPanel.unit(AlertType.HELP_REQUEST_REMINDER));
        assertNull(AlertRulesPanel.unit(AlertType.LOW_FUEL));
    }
}
