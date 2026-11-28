package com.fleetops.ui.dispatcher;

import static com.fleetops.ui.dispatcher.CaseFixtures.DISPATCHER;
import static com.fleetops.ui.dispatcher.CaseFixtures.OPERATOR;
import static com.fleetops.ui.dispatcher.CaseFixtures.incident;
import static com.fleetops.ui.dispatcher.CaseFixtures.message;
import static com.fleetops.ui.dispatcher.CaseFixtures.request;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Which buttons are offered (CaseActions) and which chat messages are shown (ChatThread). */
@Tag("unit")
class CaseActionsTest {

    private final Vessel iris = DispatcherFixtures.vessel(9);
    private final Incident engine = incident(3, iris, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.ACKNOWLEDGED, 0);
    private final AssistanceRequest tow = request(3, iris, AssistanceType.TOWING, IncidentStatus.OPEN, 0);

    @Test
    void theCurrentStatusAndEverythingOfAResolvedRecordAreDisabled() {
        CaseRow row = CaseRow.of(engine);
        assertTrue(CaseActions.canRespond(row));
        assertFalse(CaseActions.canSetStatus(row, IncidentStatus.ACKNOWLEDGED));
        assertTrue(CaseActions.canSetStatus(row, IncidentStatus.OPEN), "going back is allowed");
        assertTrue(CaseActions.canSetStatus(row, IncidentStatus.RESOLVED));

        engine.setStatus(IncidentStatus.RESOLVED);
        CaseRow resolved = CaseRow.of(engine);
        assertFalse(CaseActions.canRespond(resolved));
        for (IncidentStatus status : IncidentStatus.values()) {
            assertFalse(CaseActions.canSetStatus(resolved, status));
        }
        assertFalse(CaseActions.canRespond(null));
    }

    @Test
    void onlyHelpRequestsThatAreNotResolvedCanBeAssigned() {
        assertTrue(CaseActions.canAssign(CaseRow.of(tow)));
        assertFalse(CaseActions.canAssign(CaseRow.of(engine)), "incidents have no assignee");
        tow.setStatus(IncidentStatus.RESOLVED);
        assertFalse(CaseActions.canAssign(CaseRow.of(tow)));
    }

    @Test
    void anOpenAlertCanBeAcknowledgedAndAnyAlertNotResolvedCanBeResolved() {
        Alert alert = new Alert(AlertType.NO_ROUTE, AlertSeverity.CRITICAL, "No route", iris);
        alert.setStatus(com.fleetops.domain.enums.AlertStatus.OPEN);
        assertTrue(CaseActions.canAcknowledge(alert));
        assertTrue(CaseActions.canResolve(alert));
        alert.acknowledge(DISPATCHER);
        assertFalse(CaseActions.canAcknowledge(alert));
        assertTrue(CaseActions.canResolve(alert));
        alert.resolve(DISPATCHER, null);
        assertFalse(CaseActions.canResolve(alert));
        assertFalse(CaseActions.canAcknowledge(null));
    }

    @Test
    void theChatShowsTheRecordsMessagesOrTheWholeVesselHistory() {
        ChatMessage aboutIncident = message(1, iris, OPERATOR, "Engine stopped", engine, null);
        ChatMessage aboutRequest = message(2, iris, DISPATCHER, "Tug on its way", null, tow);
        ChatMessage general = message(3, iris, OPERATOR, "Weather is bad", null, null);
        List<ChatMessage> history = List.of(aboutIncident, aboutRequest, general);

        assertEquals(List.of(aboutIncident), ChatThread.select(history, CaseRow.of(engine), false),
                "incident #3 and help request #3 keep their own messages");
        assertEquals(List.of(aboutRequest), ChatThread.select(history, CaseRow.of(tow), false));
        assertEquals(history, ChatThread.select(history, CaseRow.of(tow), true));
    }

    @Test
    void onlyAMessageAboutTheOpenVesselReloadsTheChat() {
        ChatMessage message = message(1, iris, OPERATOR, "Hello", null, null);
        assertTrue(ChatThread.concerns(new FleetEvent(FleetEventType.CHAT_MESSAGE, message), 9));
        assertFalse(ChatThread.concerns(new FleetEvent(FleetEventType.CHAT_MESSAGE, message), 4));
        assertFalse(ChatThread.concerns(new FleetEvent(FleetEventType.INCIDENT_REPORTED, engine), 9));
    }
}
