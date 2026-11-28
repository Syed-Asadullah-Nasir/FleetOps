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
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Texts of the Alerts and Incidents tabs and the chat. */
@Tag("unit")
class IncidentTextTest {

    private final Vessel iris = DispatcherFixtures.vessel(9);
    private final Incident engine = incident(3, iris, IncidentType.MECHANICAL, IncidentSeverity.HIGH, IncidentStatus.OPEN, 0);
    private final AssistanceRequest tow = request(2, iris, AssistanceType.TOWING, IncidentStatus.OPEN, 0);

    @Test
    void helpRequestsShowNoSeverityAndIncidentsNoAssignee() {
        assertEquals("High", IncidentText.severity(CaseRow.of(engine)));
        assertEquals("-", IncidentText.severity(CaseRow.of(tow)));
        assertEquals("-", IncidentText.assignee(CaseRow.of(engine)));
        assertEquals("Not assigned", IncidentText.assignee(CaseRow.of(tow)));
        tow.setAssignedTo(DISPATCHER);
        assertEquals("Dora Dispatcher", IncidentText.assignee(CaseRow.of(tow)));
    }

    @Test
    void theLoginNoticeCountsTheWaitingRequests() {
        assertEquals("1 help request is waiting for an answer.", IncidentText.waitingNotice(1));
        assertEquals("3 help requests are waiting for an answer.", IncidentText.waitingNotice(3));
    }

    @Test
    void aStaleCopyIsRecognisedAndExplained() {
        assertEquals("This alert was changed by someone else. Please reload.", IncidentText.staleCopy("alert"));
        assertEquals("This help request was changed by someone else. Please reload.", IncidentText.staleCopy("help request"));
        assertTrue(IncidentText.isStale(new ConcurrentUpdateException("alert")));
        assertTrue(IncidentText.isStale(new RuntimeException(new ConcurrentUpdateException("incident"))));
        assertFalse(IncidentText.isStale(new ValidationException("status", "Already resolved")));
    }

    @Test
    void chatHeadingsNameTimeSenderAndOnRequestTheRecord() {
        var linked = message(5, iris, DISPATCHER, "Tug on its way", engine, null);
        var general = message(6, iris, OPERATOR, "Thanks", null, null);

        assertEquals("01 Dec, 08:05 · Dora Dispatcher (Dispatcher)", IncidentText.chatHeading(linked, false));
        assertEquals("01 Dec, 08:05 · Dora Dispatcher (Dispatcher) · Incident #3", IncidentText.chatHeading(linked, true));
        assertEquals("General", IncidentText.chatRecord(general));
        assertEquals("Help request #2", IncidentText.chatRecord(message(7, iris, OPERATOR, "Hi", null, tow)));
    }

    @Test
    void anAlertResolvedByTheSystemShowsSystemAndItsNote() {
        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Low fuel", iris);
        assertEquals("-", IncidentText.handledBy(alert));
        assertEquals("", IncidentText.note(alert));
        alert.resolve(null, "auto-resolved");
        assertEquals("System", IncidentText.handledBy(alert));
        assertEquals("auto-resolved", IncidentText.note(alert));

        Alert handled = new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "Incident #3 from Iris", iris);
        handled.acknowledge(DISPATCHER);
        assertEquals("Dora Dispatcher", IncidentText.handledBy(handled));
    }
}
