package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.ErrorMessages;

/**
 * Sends a help request together with its optional note (FR-46, FR-48). A help request has no description column,
 * so the note the Operator may write is sent as the first chat message linked to the request: the Dispatcher
 * sees it in the chat when the request is selected. The request is saved by the service in one transaction with
 * its alert (NFR-07); the note is a second, separate step, so a failure of the note never undoes the request
 * and the operator is told so. Runs off the Swing thread; no Swing code.
 */
public final class AssistanceFlow {

    private AssistanceFlow() {
    }

    /**
     * Sends the request and then the note, if there is one.
     *
     * @param incidents the incident and help request service
     * @param chat the chat service
     * @param type the kind of help
     * @param linked the incident of the vessel the request belongs to, or {@code null}
     * @param note what the operator wants to tell the Dispatcher, or {@code null} or blank for nothing
     * @return the saved help request
     * @throws ValidationException if the note is too long (nothing was sent), or the service refuses the request
     * @throws FleetOpsException if the request was sent but its note could not be; the message says so
     */
    public static AssistanceRequest submit(IncidentService incidents, ChatService chat, AssistanceType type,
            Incident linked, String note) {
        String text = note == null ? "" : note.trim();
        if (text.length() > ChatService.MAX_MESSAGE_LENGTH) {
            throw new ValidationException("note", "The note can have at most " + ChatService.MAX_MESSAGE_LENGTH
                    + " characters. Please shorten it. Nothing was sent.");
        }
        AssistanceRequest saved = incidents.requestAssistance(ReportDrafts.request(type, linked));
        if (!text.isEmpty()) {
            try {
                chat.send(saved.getVessel().getVesselId(), text, null, saved.getRequestId());
            } catch (RuntimeException e) {
                throw new FleetOpsException("Your help request " + OperatorText.reportId(saved)
                        + " was sent, but your note was not: " + ErrorMessages.messageFor(e)
                        + " Please write the note in the chat.", e);
            }
        }
        return saved;
    }
}
