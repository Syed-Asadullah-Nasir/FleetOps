package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.ui.common.RoleLabels;
import com.fleetops.ui.map.MapFormat;

/**
 * Texts of the Dispatcher's Alerts and Incidents tabs and of the chat: columns, the FR-82 notice, the FR-83
 * stale-copy message and chat lines. Pure (no Swing), unit-tested.
 */
public final class IncidentText {

    /** Shown in a column that does not apply to the row, for example the severity of a help request. */
    public static final String NONE = "-";

    /** Asked before a new response replaces the earlier one (one response per record). */
    public static final String REPLACE_RESPONSE = "This replaces your earlier response. Continue?\n\n"
            + "For follow-up messages, use the chat instead.";

    private IncidentText() {
    }

    /**
     * Names the severity of an incident.
     *
     * @param row the row
     * @return for example "High", or {@value #NONE} for a help request, which has no severity
     */
    public static String severity(CaseRow row) {
        return row.severity() == null ? NONE : MapFormat.words(row.severity());
    }

    /**
     * Names who a help request is assigned to.
     *
     * @param row the row
     * @return the Dispatcher's name, "Not assigned", or {@value #NONE} for an incident, which has no assignee
     */
    public static String assignee(CaseRow row) {
        if (row.kind() == CaseRow.Kind.INCIDENT) {
            return NONE;
        }
        return row.assignee() == null ? "Not assigned" : row.assignee().getFullName();
    }

    /**
     * Names a user with the role, as in chat lines.
     *
     * @param user the user, or {@code null}
     * @return for example "Dora (Dispatcher)"
     */
    public static String person(User user) {
        if (user == null) {
            return NONE;
        }
        return user.getFullName() + " (" + RoleLabels.displayName(user.getRole()) + ")";
    }

    /**
     * Tells the Dispatcher at login how many help requests are waiting for an answer (FR-82).
     *
     * @param count the number of open help requests, more than zero
     * @return the notice
     */
    public static String waitingNotice(int count) {
        return count == 1 ? "1 help request is waiting for an answer."
                : count + " help requests are waiting for an answer.";
    }

    /**
     * The message for a copy that someone else changed meanwhile (FR-83).
     *
     * @param what "alert", "incident" or "help request"
     * @return for example "This alert was changed by someone else. Please reload."
     */
    public static String staleCopy(String what) {
        return "This " + what + " was changed by someone else. Please reload.";
    }

    /**
     * Tells whether an error means that the copy on screen is stale (FR-83).
     *
     * @param error the error from a service call
     * @return {@code true} for a {@link ConcurrentUpdateException}, also when wrapped
     */
    public static boolean isStale(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConcurrentUpdateException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Names the record a chat message belongs to.
     *
     * @param message the message
     * @return for example "Incident #3", or "General" for a message about the vessel only
     */
    public static String chatRecord(ChatMessage message) {
        if (message.getIncident() != null) {
            return "Incident #" + message.getIncident().getIncidentId();
        }
        if (message.getAssistanceRequest() != null) {
            return "Help request #" + message.getAssistanceRequest().getRequestId();
        }
        return "General";
    }

    /**
     * Formats the heading of a chat message: time, sender and, when the whole vessel history is shown, the record.
     *
     * @param message the message
     * @param withRecord whether to name the record the message belongs to
     * @return for example "01 Dec, 08:15 · Dora (Dispatcher) · Incident #3"
     */
    public static String chatHeading(ChatMessage message, boolean withRecord) {
        String heading = DispatcherText.shortTime(message.getSentAt()) + " · " + person(message.getSender());
        return withRecord ? heading + " · " + chatRecord(message) : heading;
    }

    /**
     * Names who handled an alert (FR-42). An alert resolved by the system without a Dispatcher shows "System".
     *
     * @param alert the alert
     * @return the Dispatcher's name, "System", or {@value #NONE}
     */
    public static String handledBy(Alert alert) {
        if (alert.getHandledBy() != null) {
            return alert.getHandledBy().getFullName();
        }
        return alert.getStatus() == AlertStatus.RESOLVED ? "System" : NONE;
    }

    /**
     * The comments and the "auto-resolved" note of an alert (FR-42, FR-81).
     *
     * @param alert the alert
     * @return the note, or an empty text
     */
    public static String note(Alert alert) {
        return alert.getResolutionNote() == null ? "" : alert.getResolutionNote();
    }
}
