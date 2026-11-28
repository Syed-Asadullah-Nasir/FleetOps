package com.fleetops.ui.dispatcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapHost;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Alerts tab: filters (FR-41), acknowledge and resolve with a comment (FR-42), the history (FR-81). */
@Tag("ui")
class AlertPanelTest {

    private final AlertService alerts = mock(AlertService.class);
    private final VesselService vessels = mock(VesselService.class);
    private final Vessel iris = DispatcherFixtures.vessel(9);

    private Alert alert(int id, AlertType type, AlertStatus status) {
        Alert alert = new Alert(type, AlertSeverity.WARNING, type + " on Iris", iris);
        alert.setAlertId(id);
        alert.setStatus(status);
        alert.setVersion(4);
        alert.setCreatedAt(CaseFixtures.T0);
        return alert;
    }

    private AlertPanel create() throws Exception {
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(iris));
        AlertPanel[] panel = new AlertPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new AlertPanel(alerts, vessels, new MapHost(new LiveMapPanel(MapSnapshot::empty, null)), null);
            panel[0].shown();
        });
        return panel[0];
    }

    @Test
    void theActiveAlertsAreListedFirstAndTheResolvedFilterShowsTheHistory() throws Exception {
        Alert open = alert(1, AlertType.LOW_FUEL, AlertStatus.OPEN);
        Alert auto = alert(2, AlertType.NO_ROUTE, AlertStatus.OPEN);
        auto.resolve(null, "auto-resolved");
        when(alerts.listAlerts(null, null, null, null)).thenReturn(List.of(open));
        when(alerts.listAlerts(null, null, null, AlertStatus.RESOLVED)).thenReturn(List.of(auto));
        AlertPanel panel = create();
        Ui.waitFor(() -> panel.alertTable().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> panel.statusBox().setSelectedIndex(3));

        Ui.waitFor(() -> panel.alertTable().getRowCount() == 1
                && "Resolved".equals(panel.alertTable().getValueAt(0, 2)));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("System", panel.alertTable().getValueAt(0, 4));
            assertEquals("auto-resolved", panel.alertTable().getValueAt(0, 5));
        });
    }

    @Test
    void theTypeFilterIsPassedToTheService() throws Exception {
        when(alerts.listAlerts(any(), any(), any(), any())).thenReturn(List.of());
        AlertPanel panel = create();

        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < panel.typeBox().getItemCount(); i++) {
                if (panel.typeBox().getItemAt(i).value() == AlertType.HELP_REQUEST) {
                    panel.typeBox().setSelectedIndex(i);
                }
            }
        });

        verify(alerts, timeout(2000)).listAlerts(AlertType.HELP_REQUEST, null, null, null);
    }

    @Test
    void anOpenAlertIsAcknowledgedWithTheVersionSeenAndTheComment() throws Exception {
        Alert open = alert(7, AlertType.INCIDENT, AlertStatus.OPEN);
        when(alerts.listAlerts(null, null, null, null)).thenReturn(List.of(open));
        AlertPanel panel = create();
        Ui.waitFor(() -> panel.alertTable().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            panel.alertTable().setRowSelectionInterval(0, 0);
            assertTrue(panel.acknowledgeButton().isEnabled());
            assertTrue(panel.resolveButton().isEnabled());
            panel.commentField().setText("Tug sent");
            panel.onAcknowledge();
        });

        verify(alerts, timeout(2000)).acknowledge(7, 4, "Tug sent");
        Ui.waitFor(() -> panel.commentField().getText().isEmpty());
    }

    @Test
    void anAcknowledgedAlertCanOnlyBeResolvedAndAResolvedOneNotAtAll() throws Exception {
        Alert acknowledged = alert(8, AlertType.LOW_FUEL, AlertStatus.OPEN);
        acknowledged.acknowledge(CaseFixtures.DISPATCHER);
        when(alerts.listAlerts(null, null, null, null)).thenReturn(List.of(acknowledged));
        AlertPanel panel = create();
        Ui.waitFor(() -> panel.alertTable().getRowCount() == 1);

        SwingUtilities.invokeAndWait(() -> {
            panel.alertTable().setRowSelectionInterval(0, 0);
            assertFalse(panel.acknowledgeButton().isEnabled());
            assertTrue(panel.resolveButton().isEnabled());
            assertEquals("Dora Dispatcher", panel.alertTable().getValueAt(0, 4));
            panel.onResolve();
        });
        verify(alerts, timeout(2000)).resolve(8, 4, "");
        verify(alerts, never()).acknowledge(anyInt(), anyInt(), anyString());
    }
}
