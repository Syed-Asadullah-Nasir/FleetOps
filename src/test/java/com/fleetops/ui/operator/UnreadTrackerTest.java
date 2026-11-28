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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The counts behind the tab badges (FR-43, FR-48, FR-51). */
@Tag("unit")
class UnreadTrackerTest {

    private final Vessel vessel = vessel(9);
    private final Incident incident = incident(14, vessel, IncidentType.MECHANICAL, IncidentSeverity.HIGH,
            IncidentStatus.OPEN, null);
    private final AssistanceRequest help = request(6, vessel, AssistanceType.TOWING, IncidentStatus.OPEN, null);
    private final UnreadTracker tracker = new UnreadTracker();

    private List<CaseRow> rows() {
        return List.of(CaseRow.of(incident), CaseRow.of(help));
    }

    // --- reports ------------------------------------------------------------------------------------

    @Test
    void theFirstLoadIsOnlyTheBaseline() {
        tracker.reportsLoaded(rows());

        assertEquals(0, tracker.unreadReports());
    }

    @Test
    void aNewResponseAndAStatusChangeEachCountOnce() {
        tracker.reportsLoaded(rows());
        incident.setResponse("Tug assigned");
        help.setStatus(IncidentStatus.IN_PROGRESS);

        tracker.reportsLoaded(rows());

        assertEquals(2, tracker.unreadReports());
        tracker.reportsLoaded(rows());
        assertEquals(2, tracker.unreadReports(), "a reload of the same change does not count again");
    }

    @Test
    void lookingAtMyVesselClearsTheCountAndLaterChangesCountAgain() {
        tracker.reportsLoaded(rows());
        incident.setResponse("Tug assigned");
        tracker.reportsLoaded(rows());

        tracker.reportsSeen();
        assertEquals(0, tracker.unreadReports());

        incident.setStatus(IncidentStatus.RESOLVED);
        tracker.reportsLoaded(rows());
        assertEquals(1, tracker.unreadReports());
    }

    @Test
    void aReportTheOperatorJustSentIsNotNewButItsLaterAnswerIs() {
        tracker.reportsLoaded(List.of(CaseRow.of(incident)));

        tracker.reportsLoaded(rows());
        assertEquals(0, tracker.unreadReports(), "the operator's own new help request");

        help.setResponse("On the way");
        tracker.reportsLoaded(rows());
        assertEquals(1, tracker.unreadReports());
    }

    // --- messages -----------------------------------------------------------------------------------

    private final List<ChatMessage> history = new ArrayList<>();

    private void say(int id, boolean fromDispatcher) {
        history.add(message(id, vessel, fromDispatcher ? DISPATCHER : OPERATOR, "text " + id));
    }

    @Test
    void theFirstChatLoadIsOnlyTheBaseline() {
        say(1, true);
        say(2, true);

        tracker.messagesLoaded(history);

        assertEquals(0, tracker.unreadMessages());
    }

    @Test
    void newDispatcherMessagesCountButTheOperatorsOwnDoNot() {
        say(1, true);
        tracker.messagesLoaded(history);
        say(2, false);
        say(3, true);
        say(4, true);

        tracker.messagesLoaded(history);

        assertEquals(2, tracker.unreadMessages());
    }

    @Test
    void seeingTheChatClearsTheCountUntilTheNextDispatcherMessage() {
        tracker.messagesLoaded(history);
        say(1, true);
        tracker.messagesLoaded(history);
        assertEquals(1, tracker.unreadMessages());

        tracker.messagesSeen();
        assertEquals(0, tracker.unreadMessages());
        tracker.messagesLoaded(history);
        assertEquals(0, tracker.unreadMessages(), "a reload of read messages stays read");

        say(2, true);
        tracker.messagesLoaded(history);
        assertEquals(1, tracker.unreadMessages());
    }

    @Test
    void anEmptyChatHasNothingNew() {
        tracker.messagesLoaded(List.of());
        tracker.messagesSeen();

        assertEquals(0, tracker.unreadMessages());
    }

    // --- titles -------------------------------------------------------------------------------------

    @Test
    void theCountGoesIntoTheTitleOnlyWhenSomethingIsNew() {
        assertEquals("My vessel", UnreadTracker.title("My vessel", 0));
        assertEquals("Report & update (3)", UnreadTracker.title("Report & update", 3));
    }
}
