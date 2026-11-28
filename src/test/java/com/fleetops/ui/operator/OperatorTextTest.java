package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.request;
import static com.fleetops.ui.operator.OperatorFixtures.vessel;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.ui.dispatcher.CaseRow;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The columns and messages of "My reports" (FR-51). */
@Tag("unit")
class OperatorTextTest {

    private final Vessel vessel = vessel(9);
    private final Incident acknowledged = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.ACKNOWLEDGED, "Standby, tug assigned");
    private final AssistanceRequest waiting = request(6, vessel, AssistanceType.FUEL_SUPPLY, IncidentStatus.OPEN, null);

    @Test
    void reportsAreNumberedAsInTheMockup() {
        assertEquals("INC-14", OperatorText.reportId(CaseRow.of(acknowledged)));
        assertEquals("HELP-6", OperatorText.reportId(CaseRow.of(waiting)));
        assertEquals("INC-14", OperatorText.reportId(acknowledged));
        assertEquals("HELP-6", OperatorText.reportId(waiting));
    }

    @Test
    void theTypeColumnSaysIncidentOrHelpAndTheKind() {
        assertEquals("Incident · Mechanical", OperatorText.type(CaseRow.of(acknowledged)));
        assertEquals("Help · Fuel supply", OperatorText.type(CaseRow.of(waiting)));
        assertEquals("Incident · Collision risk", OperatorText.type(CaseRow.of(
                incident(2, vessel, IncidentType.COLLISION_RISK, IncidentSeverity.LOW, IncidentStatus.OPEN, null))));
    }

    @Test
    void statusesAreWords() {
        assertEquals("Open", OperatorText.status(IncidentStatus.OPEN));
        assertEquals("In progress", OperatorText.status(IncidentStatus.IN_PROGRESS));
        assertEquals("Resolved", OperatorText.status(IncidentStatus.RESOLVED));
    }

    @Test
    void theResponseColumnShowsTheDispatchersAnswerOrWhatIsGoingOn() {
        assertEquals("Standby, tug assigned", OperatorText.response(CaseRow.of(acknowledged)));
        assertEquals(OperatorText.WAITING, OperatorText.response(CaseRow.of(waiting)));
        waiting.setResponse("   ");
        assertEquals(OperatorText.WAITING, OperatorText.response(CaseRow.of(waiting)), "blank is no answer");
        waiting.setStatus(IncidentStatus.RESOLVED);
        assertEquals(OperatorText.NO_RESPONSE, OperatorText.response(CaseRow.of(waiting)));
    }

    @Test
    void anIncidentIsOfferedWithNumberTypeAndSeverityForLinkingAHelpRequest() {
        assertEquals("INC-14 · Mechanical · High", OperatorText.incidentChoice(acknowledged));
    }

    @Test
    void messagesAfterAnActionNameTheReport() {
        assertEquals("Your incident INC-14 was sent to the Dispatchers.", OperatorText.incidentSent(acknowledged));
        assertEquals("Your help request HELP-6 was sent to the Dispatchers.", OperatorText.requestSent(waiting));
        assertEquals("Your progress update was saved. The Dispatchers see it on their map.", OperatorText.progressSent());
    }

    @Test
    void chatHeadingsNameTheSenderAndTheRecordNumberOfMyReports() {
        ChatMessage fromDispatcher = OperatorFixtures.message(1, vessel, OperatorFixtures.DISPATCHER, "Tug assigned");
        fromDispatcher.setAssistanceRequest(waiting);
        ChatMessage aboutIncident = OperatorFixtures.message(2, vessel, OperatorFixtures.OPERATOR, "Vibration stopped");
        aboutIncident.setIncident(acknowledged);
        ChatMessage general = OperatorFixtures.message(3, vessel, OperatorFixtures.OPERATOR, "Hello");

        assertEquals("08 Nov, 11:54 · Dina Dispatcher (Dispatcher)", OperatorText.chatHeading(fromDispatcher, false));
        assertEquals("08 Nov, 11:54 · Dina Dispatcher (Dispatcher) · HELP-6", OperatorText.chatHeading(fromDispatcher, true));
        assertEquals("08 Nov, 11:54 · Omar Operator (Vessel Operator) · INC-14", OperatorText.chatHeading(aboutIncident, true));
        assertEquals("08 Nov, 11:54 · Omar Operator (Vessel Operator) · General", OperatorText.chatHeading(general, true));
        assertEquals("HELP-6", OperatorText.chatRecord(fromDispatcher));
    }

    @Test
    void submittedTimesUseTheShortFormat() {
        assertEquals("08 Nov, 11:52", OperatorText.submitted(LocalDateTime.of(2026, 11, 8, 11, 52)));
        assertEquals("", OperatorText.submitted(null));
    }
}
