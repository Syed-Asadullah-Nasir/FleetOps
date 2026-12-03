package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.ErrorMessages;

/** Sends a help request together with its optional note (FR-46, FR-48). */
public final class AssistanceFlow {

    private AssistanceFlow() {
    }

    /** Sends the request and then the note, if there is one. */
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
