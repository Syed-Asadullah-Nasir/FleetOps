package com.fleetops.ui.operator;

import static com.fleetops.ui.operator.OperatorFixtures.DISPATCHER;
import static com.fleetops.ui.operator.OperatorFixtures.OPERATOR;
import static com.fleetops.ui.operator.OperatorFixtures.incident;
import static com.fleetops.ui.operator.OperatorFixtures.message;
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
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The texts of the report details, the reports summary and the chat lines for the operator (FR-48, FR-51). */
@Tag("unit")
class OperatorTextDetailsTest {

    private final Vessel vessel = vessel(9);
    private final Incident open = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, null);
    private final AssistanceRequest help = request(6, vessel, AssistanceType.TOWING, IncidentStatus.ACKNOWLEDGED, "On the way");

    @Test
    void closedRelatedAndDescriptionLines() {
        assertEquals("-", OperatorText.closed(CaseRow.of(open)));
        open.setStatus(IncidentStatus.RESOLVED);
        open.setResolvedAt(LocalDateTime.of(2026, 11, 8, 14, 5));
        assertEquals("08 Nov, 14:05", OperatorText.closed(CaseRow.of(open)));

        assertEquals("-", OperatorText.relatedIncident(CaseRow.of(open)));
        assertEquals("None", OperatorText.relatedIncident(CaseRow.of(help)));
        help.setIncident(open);
        assertEquals("INC-14", OperatorText.relatedIncident(CaseRow.of(help)));

        assertEquals("Engine vibration", OperatorText.description(CaseRow.of(open)));
        assertEquals("A help request has no description of its own. Its note, if you wrote one, is the first message "
                + "about it in the chat.", OperatorText.description(CaseRow.of(help)));
    }

    @Test
    void theSummaryCountsTheReportsThatAreStillOpenAndThoseWaitingForAnAnswer() {
        AssistanceRequest waiting = request(7, vessel, AssistanceType.ESCORT, IncidentStatus.OPEN, null);
        Incident done = incident(4, vessel, IncidentType.OTHER, IncidentSeverity.LOW, IncidentStatus.RESOLVED, "Ok");

        assertEquals("3 reports · 2 not resolved · 1 waiting for an answer", OperatorText.reportsSummary(
                List.of(CaseRow.of(help), CaseRow.of(waiting), CaseRow.of(done))));
        assertEquals("1 report · all resolved", OperatorText.reportsSummary(List.of(CaseRow.of(done))));
        assertEquals("No reports yet", OperatorText.reportsSummary(List.of()));
    }

    @Test
    void theChatSaysWhereTheNextMessageGoes() {
        assertEquals("Your message goes to the Dispatchers as a general message.", OperatorText.chatTarget(null));
        assertEquals("Your message goes to the Dispatchers about HELP-6.", OperatorText.chatTarget(CaseRow.of(help)));
    }

    @Test
    void theOperatorsOwnMessagesAreHeadedYou() {
        ChatMessage mine = message(1, vessel, OPERATOR, "Engine dead");
        mine.setAssistanceRequest(help);
        ChatMessage theirs = message(2, vessel, DISPATCHER, "Tug assigned");

        assertEquals("08 Nov, 11:54 · You · HELP-6", OperatorText.chatHeadingForOperator(mine, true));
        assertEquals("08 Nov, 11:54 · You", OperatorText.chatHeadingForOperator(mine, false));
        assertEquals("08 Nov, 11:54 · Dina Dispatcher (Dispatcher)", OperatorText.chatHeadingForOperator(theirs, false));
    }
}
