package com.fleetops.ui.operator;

import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.DispatcherText;
import com.fleetops.ui.dispatcher.IncidentText;
import com.fleetops.ui.map.MapFormat;
import java.time.LocalDateTime;

/**
 * Texts of the Operator screen: the numbers of the operator's reports, the columns of "My reports", the
 * Dispatcher's response and the messages after an action. Pure (no Swing), unit-tested.
 */
public final class OperatorText {

    /** Shown in the response column while a Dispatcher has not answered. */
    public static final String WAITING = "Waiting for the Dispatcher";

    /** Shown for a closed record that has no response text. */
    public static final String NO_RESPONSE = "No response text";

    private OperatorText() {
    }

    /**
     * Names a report as in the mockup.
     *
     * @param row the incident or help request
     * @return for example "INC-14" or "HELP-6"
     */
    public static String reportId(CaseRow row) {
        return (row.kind() == CaseRow.Kind.INCIDENT ? "INC-" : "HELP-") + row.id();
    }

    /**
     * Names a saved incident.
     *
     * @param incident the incident
     * @return for example "INC-14"
     */
    public static String reportId(Incident incident) {
        return "INC-" + incident.getIncidentId();
    }

    /**
     * Names a saved help request.
     *
     * @param request the help request
     * @return for example "HELP-6"
     */
    public static String reportId(AssistanceRequest request) {
        return "HELP-" + request.getRequestId();
    }

    /**
     * Names the type of a report in the "Type" column.
     *
     * @param row the incident or help request
     * @return for example "Incident · Mechanical" or "Help · Towing"
     */
    public static String type(CaseRow row) {
        return (row.kind() == CaseRow.Kind.INCIDENT ? "Incident · " : "Help · ") + MapFormat.words(row.type());
    }

    /**
     * Names the status of a report.
     *
     * @param status the status
     * @return for example "In progress"
     */
    public static String status(IncidentStatus status) {
        return MapFormat.words(status);
    }

    /**
     * Shows the Dispatcher's answer to a report (FR-51): the response text, or what is going on without one.
     *
     * @param row the incident or help request
     * @return the response, {@value #WAITING} while it is Open and unanswered, otherwise {@value #NO_RESPONSE}
     */
    public static String response(CaseRow row) {
        if (row.response() != null && !row.response().isBlank()) {
            return row.response();
        }
        return row.status() == IncidentStatus.OPEN ? WAITING : NO_RESPONSE;
    }

    /**
     * Describes an incident in the choice of the incident a help request belongs to.
     *
     * @param incident the incident
     * @return for example "INC-14 · Mechanical · High"
     */
    public static String incidentChoice(Incident incident) {
        return reportId(incident) + " · " + MapFormat.words(incident.getIncidentType()) + " · "
                + MapFormat.words(incident.getSeverity());
    }

    /**
     * Confirms to the operator that an incident was sent.
     *
     * @param incident the saved incident
     * @return the message
     */
    public static String incidentSent(Incident incident) {
        return "Your incident " + reportId(incident) + " was sent to the Dispatchers.";
    }

    /**
     * Confirms to the operator that a help request was sent.
     *
     * @param request the saved help request
     * @return the message
     */
    public static String requestSent(AssistanceRequest request) {
        return "Your help request " + reportId(request) + " was sent to the Dispatchers.";
    }

    /**
     * Confirms a progress update.
     *
     * @return the message
     */
    public static String progressSent() {
        return "Your progress update was saved. The Dispatchers see it on their map.";
    }

    /**
     * Names the record a chat message belongs to, with the numbers of "My reports".
     *
     * @param message the message
     * @return for example "INC-3" or "HELP-1", or "General" for a message about the vessel only
     */
    public static String chatRecord(ChatMessage message) {
        if (message.getIncident() != null) {
            return "INC-" + message.getIncident().getIncidentId();
        }
        if (message.getAssistanceRequest() != null) {
            return "HELP-" + message.getAssistanceRequest().getRequestId();
        }
        return "General";
    }

    /**
     * Formats the heading of a chat message: time, sender and, when the whole history is shown, the record.
     *
     * @param message the message
     * @param withRecord whether to name the record the message belongs to
     * @return for example "08 Nov, 11:54 · Dina Dispatcher (Dispatcher) · HELP-1"
     */
    public static String chatHeading(ChatMessage message, boolean withRecord) {
        String heading = DispatcherText.shortTime(message.getSentAt()) + " · " + IncidentText.person(message.getSender());
        return withRecord ? heading + " · " + chatRecord(message) : heading;
    }

    /**
     * Formats the heading of a chat message for the operator: the operator's own messages say "You".
     *
     * @param message the message
     * @param withRecord whether to name the record the message belongs to
     * @return for example "08 Nov, 11:54 · You · HELP-1" or "08 Nov, 11:55 · Dina Dispatcher (Dispatcher)"
     */
    public static String chatHeadingForOperator(ChatMessage message, boolean withRecord) {
        boolean own = message.getSender() != null && message.getSender().getRole() == Role.VESSEL_OPERATOR;
        String heading = DispatcherText.shortTime(message.getSentAt()) + " · "
                + (own ? "You" : IncidentText.person(message.getSender()));
        return withRecord ? heading + " · " + chatRecord(message) : heading;
    }

    /**
     * Says where the next chat message goes (FR-48).
     *
     * @param row the selected report, or {@code null}
     * @return the sentence under the input field
     */
    public static String chatTarget(CaseRow row) {
        return row == null ? "Your message goes to the Dispatchers as a general message."
                : "Your message goes to the Dispatchers about " + reportId(row) + ".";
    }

    /**
     * Says when a report was closed.
     *
     * @param row the report
     * @return the time it was resolved, or "-"
     */
    public static String closed(CaseRow row) {
        return row.closed() == null ? "-" : DispatcherText.shortTime(row.closed());
    }

    /**
     * Names the incident a help request belongs to.
     *
     * @param row the report
     * @return "INC-n", "None" for a help request without one, or "-" for an incident
     */
    public static String relatedIncident(CaseRow row) {
        if (row.kind() == CaseRow.Kind.INCIDENT) {
            return "-";
        }
        return row.linkedIncident() == null ? "None" : "INC-" + row.linkedIncident();
    }

    /**
     * Says what was reported.
     *
     * @param row the report
     * @return the incident's description, or where a help request's note is
     */
    public static String description(CaseRow row) {
        if (row.kind() == CaseRow.Kind.INCIDENT) {
            return row.description() == null || row.description().isBlank() ? "-" : row.description();
        }
        return "A help request has no description of its own. Its note, if you wrote one, is the first message "
                + "about it in the chat.";
    }

    /**
     * Sums up the operator's reports for the heading of "My reports".
     *
     * @param rows the reports
     * @return for example "3 reports · 2 not resolved · 1 waiting for an answer"
     */
    public static String reportsSummary(java.util.List<CaseRow> rows) {
        if (rows.isEmpty()) {
            return "No reports yet";
        }
        long open = rows.stream().filter(r -> r.status() != IncidentStatus.RESOLVED).count();
        long waiting = rows.stream().filter(r -> r.status() == IncidentStatus.OPEN
                && (r.response() == null || r.response().isBlank())).count();
        String text = rows.size() + (rows.size() == 1 ? " report" : " reports");
        if (open == 0) {
            return text + " · all resolved";
        }
        text += " · " + open + " not resolved";
        return waiting == 0 ? text : text + " · " + waiting + " waiting for an answer";
    }

    /**
     * Formats a time for the "Submitted" column.
     *
     * @param time the time
     * @return for example "08 Nov, 11:52"
     */
    public static String submitted(LocalDateTime time) {
        return DispatcherText.shortTime(time);
    }
}
