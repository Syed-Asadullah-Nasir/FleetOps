package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.ui.dispatcher.CaseRow;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The details of the selected report, with the whole response (FR-51). */
@Tag("ui")
class ReportDetailPanelTest {

    private final Vessel vessel = vessel(9);

    private ReportDetailPanel panelShowing(CaseRow row) throws Exception {
        ReportDetailPanel[] panel = new ReportDetailPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new ReportDetailPanel();
            panel[0].show(row);
        });
        return panel[0];
    }

    @Test
    void anIncidentShowsWhatWasReportedAndTheWholeResponse() throws Exception {
        Incident incident = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.ACKNOWLEDGED,
                "Standby, a tug is assigned and will reach you in about two hours. Keep reduced speed.");

        ReportDetailPanel panel = panelShowing(CaseRow.of(incident));

        assertEquals("INC-14 · Incident · Mechanical", panel.titleText());
        assertEquals("Engine vibration", panel.descriptionText());
        assertEquals("Standby, a tug is assigned and will reach you in about two hours. Keep reduced speed.",
                panel.responseText());
        assertEquals("-", panel.relatedText(), "incidents belong to no other report");
        assertFalse(panel.showsHint());
    }

    @Test
    void aHelpRequestNamesItsIncidentAndPointsToTheChatForItsNote() throws Exception {
        AssistanceRequest request = request(6, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);
        request.setIncident(incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null));

        ReportDetailPanel panel = panelShowing(CaseRow.of(request));

        assertEquals("HELP-6 · Help · Towing", panel.titleText());
        assertEquals("INC-14", panel.relatedText());
        assertTrue(panel.descriptionText().contains("chat"), panel.descriptionText());
        assertEquals(OperatorText.WAITING, panel.responseText());
    }

    @Test
    void withoutASelectionTheHintIsShown() throws Exception {
        ReportDetailPanel panel = panelShowing(null);

        assertTrue(panel.showsHint());
        assertNull(panel.titleText());
    }
}
