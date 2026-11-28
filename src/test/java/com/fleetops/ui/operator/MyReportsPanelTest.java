package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Ui;
import com.fleetops.ui.dispatcher.CaseRow;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** "My reports" (FR-51): own incidents and help requests, newest first, with status and the Dispatcher's response. */
@Tag("ui")
class MyReportsPanelTest {

    private final Vessel vessel = vessel(9);
    private final IncidentService incidents = mock(IncidentService.class);
    private final List<CaseRow> selections = new CopyOnWriteArrayList<>();
    private final Incident oldResolved = incident(4, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.RESOLVED,
            "Repaired at sea");
    private final Incident acknowledged = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.ACKNOWLEDGED, "Standby, tug assigned");
    private final AssistanceRequest waiting = request(6, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);

    private MyReportsPanel panel(FleetEventPublisher events) throws Exception {
        oldResolved.setReportedAt(LocalDateTime.of(2026, 11, 3, 14, 12));
        acknowledged.setReportedAt(LocalDateTime.of(2026, 11, 8, 11, 50));
        waiting.setCreatedAt(LocalDateTime.of(2026, 11, 8, 11, 52));
        when(incidents.myIncidents()).thenAnswer(call -> List.of(oldResolved, acknowledged));
        when(incidents.myRequests()).thenAnswer(call -> List.of(waiting));
        MyReportsPanel[] panel = new MyReportsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new MyReportsPanel(incidents, events, selections::add);
            panel[0].reload();
        });
        Ui.waitFor(() -> panel[0].rows().size() == 3);
        return panel[0];
    }

    @Test
    void theOperatorSeesOwnIncidentsAndHelpRequestsNewestFirstWithStatusAndResponse() throws Exception {
        MyReportsPanel panel = panel(null);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(List.of("HELP-6", "INC-14", "INC-4"), columnValues(panel, 0));
            assertEquals(List.of("Help · Towing", "Incident · Mechanical", "Incident · Other"), columnValues(panel, 1));
            assertEquals(List.of("-", "High", "Low"), columnValues(panel, 2));
            assertEquals(List.of("08 Nov, 11:52", "08 Nov, 11:50", "03 Nov, 14:12"), columnValues(panel, 3));
            assertEquals(List.of("Open", "Acknowledged", "Resolved"), columnValues(panel, 4));
            assertEquals(List.of(OperatorText.WAITING, "Standby, tug assigned", "Repaired at sea"), columnValues(panel, 5));
            assertFalse(panel.emptyLabel().isVisible());
        });
    }

    private static List<String> columnValues(MyReportsPanel panel, int column) {
        List<String> values = new ArrayList<>();
        for (int i = 0; i < panel.table().getRowCount(); i++) {
            values.add(String.valueOf(panel.table().getValueAt(i, column)));
        }
        return values;
    }

    @Test
    void whenThereAreNoReportsTheOperatorIsToldSo() throws Exception {
        when(incidents.myIncidents()).thenReturn(List.of());
        when(incidents.myRequests()).thenReturn(List.of());
        MyReportsPanel[] panel = new MyReportsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new MyReportsPanel(incidents, null, selections::add);
            panel[0].reload();
        });

        Ui.waitFor(() -> panel[0].emptyLabel().isVisible());
        assertEquals("You have not reported anything yet.", panel[0].emptyLabel().getText());
        assertTrue(panel[0].rows().isEmpty());
    }

    @Test
    void nothingIsLoadedUntilTheScreenAsksBecauseWithoutAVesselTheServicesRefuse() throws Exception {
        MyReportsPanel[] panel = new MyReportsPanel[1];

        SwingUtilities.invokeAndWait(() -> panel[0] = new MyReportsPanel(incidents, null, selections::add));
        Thread.sleep(200);

        org.mockito.Mockito.verifyNoInteractions(incidents);
        assertTrue(panel[0].rows().isEmpty());
    }

    @Test
    void selectingARowTellsTheChatWhichRecordItIsAbout() throws Exception {
        MyReportsPanel panel = panel(null);

        SwingUtilities.invokeAndWait(() -> panel.table().setRowSelectionInterval(1, 1));

        Ui.waitFor(() -> !selections.isEmpty());
        assertEquals("INC-14", OperatorText.reportId(selections.get(selections.size() - 1)));
        assertEquals("INC-14", OperatorText.reportId(panel.selectedRow()));
    }

    @Test
    void anAnswerArrivingByEventIsShownAndTheSelectionStays() throws Exception {
        FleetEventPublisher events = new FleetEventPublisher();
        MyReportsPanel panel = panel(events);
        // the panel is not in a showing window in a test, so reload by hand as the event would
        SwingUtilities.invokeAndWait(() -> panel.table().setRowSelectionInterval(0, 0));
        waiting.setStatus(IncidentStatus.ACKNOWLEDGED);
        waiting.setResponse("Tug is on its way");

        SwingUtilities.invokeAndWait(panel::reload);

        Ui.waitFor(() -> "Tug is on its way".equals(String.valueOf(panel.table().getValueAt(0, 5))));
        assertEquals("HELP-6", OperatorText.reportId(panel.selectedRow()));
        assertEquals("Acknowledged", String.valueOf(panel.table().getValueAt(0, 4)));
    }

    @Test
    void statusColoursFollowTheMapLegend() {
        assertNotNull(MyReportsPanel.colour(IncidentStatus.OPEN));
        assertEquals(MyReportsPanel.colour(IncidentStatus.ACKNOWLEDGED), MyReportsPanel.colour(IncidentStatus.IN_PROGRESS));
        assertFalse(MyReportsPanel.colour(IncidentStatus.OPEN).equals(MyReportsPanel.colour(IncidentStatus.RESOLVED)));
    }

    @Test
    void mergeSortsByTimeNewestFirstAndBreaksTiesByNumber() {
        Incident a = incident(1, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.OPEN, null);
        Incident b = incident(2, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.OPEN, null);
        AssistanceRequest r = request(3, vessel, AssistanceType.OTHER, IncidentStatus.OPEN, null);
        LocalDateTime t = LocalDateTime.of(2026, 11, 8, 12, 0);
        a.setReportedAt(t);
        b.setReportedAt(t);
        r.setCreatedAt(t.minusMinutes(5));

        List<CaseRow> rows = MyReportsPanel.merge(List.of(a, b), List.of(r));

        assertEquals(List.of("INC-2", "INC-1", "HELP-3"), rows.stream().map(OperatorText::reportId).toList());
    }
}
