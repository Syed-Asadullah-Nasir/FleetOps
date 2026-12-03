package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.User;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.ui.common.RoleLabels;
import com.fleetops.ui.map.MapFormat;

/** Texts of the Alerts and Incidents tabs and the chat. */
public final class IncidentText {

    public static final String NONE = "-";

    public static final String REPLACE_RESPONSE = "This replaces your earlier response. Continue?\n\n"
            + "For follow-up messages, use the chat instead.";

    private IncidentText() {
    }

    /** Names the severity of an incident. */
    public static String severity(CaseRow row) {
        return row.severity() == null ? NONE : MapFormat.words(row.severity());
    }

    /** Names who a help request is assigned to. */
    public static String assignee(CaseRow row) {
        if (row.kind() == CaseRow.Kind.INCIDENT) {
            return NONE;
        }
        return row.assignee() == null ? "Not assigned" : row.assignee().getFullName();
    }

    /** Names a user with the role, as in chat lines. */
    public static String person(User user) {
        if (user == null) {
            return NONE;
        }
        return user.getFullName() + " (" + RoleLabels.displayName(user.getRole()) + ")";
    }

    /** Tells the Dispatcher at login how many help requests are waiting for an answer (FR-82). */
    public static String waitingNotice(int count) {
        return count == 1 ? "1 help request is waiting for an answer."
                : count + " help requests are waiting for an answer.";
    }

    /** The message for a copy that someone else changed meanwhile (FR-83). */
    public static String staleCopy(String what) {
        return "This " + what + " was changed by someone else. Please reload.";
    }

    /** Tells whether an error means that the copy on screen is stale (FR-83). */
    public static boolean isStale(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConcurrentUpdateException) {
                return true;
            }
        }
        return false;
    }

    /** Names the record a chat message belongs to. */
    public static String chatRecord(ChatMessage message) {
        if (message.getIncident() != null) {
            return "Incident #" + message.getIncident().getIncidentId();
        }
        if (message.getAssistanceRequest() != null) {
            return "Help request #" + message.getAssistanceRequest().getRequestId();
        }
        return "General";
    }

    /** Formats the heading of a chat message: time, sender and, when the whole vessel history is shown, the record. */
    public static String chatHeading(ChatMessage message, boolean withRecord) {
        String heading = DispatcherText.shortTime(message.getSentAt()) + " · " + person(message.getSender());
        return withRecord ? heading + " · " + chatRecord(message) : heading;
    }

    /** Names who handled an alert (FR-42). */
    public static String handledBy(Alert alert) {
        if (alert.getHandledBy() != null) {
            return alert.getHandledBy().getFullName();
        }
        return alert.getStatus() == AlertStatus.RESOLVED ? "System" : NONE;
    }

    /** The comments and the "auto-resolved" note of an alert (FR-42, FR-81). */
    public static String note(Alert alert) {
        return alert.getResolutionNote() == null ? "" : alert.getResolutionNote();
    }
}
