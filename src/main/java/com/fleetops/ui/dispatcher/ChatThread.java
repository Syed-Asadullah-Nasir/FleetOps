package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.ChatMessage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import java.util.List;

/**
 * Chooses the chat messages the Dispatcher's chat shows (FR-48): by default those of the selected incident or
 * help request, or every message of its vessel when "Show all messages of this vessel" is ticked. Pure (no
 * Swing), unit-tested.
 */
public final class ChatThread {

    private ChatThread() {
    }

    /**
     * Picks the messages to show.
     *
     * @param history every message of the vessel, oldest first, as {@code ChatService.history} returns them
     * @param row the selected record
     * @param allOfVessel whether to show the whole vessel history
     * @return the messages, oldest first
     */
    public static List<ChatMessage> select(List<ChatMessage> history, CaseRow row, boolean allOfVessel) {
        if (allOfVessel) {
            return List.copyOf(history);
        }
        return history.stream().filter(m -> belongsTo(m, row)).toList();
    }

    /**
     * Tells whether a message belongs to a record.
     *
     * @param message the message
     * @param row the record
     * @return {@code true} if the message is linked to that incident or help request
     */
    public static boolean belongsTo(ChatMessage message, CaseRow row) {
        return switch (row.kind()) {
            case INCIDENT -> message.getIncident() != null && message.getIncident().getIncidentId() == row.id();
            case HELP_REQUEST -> message.getAssistanceRequest() != null
                    && message.getAssistanceRequest().getRequestId() == row.id();
        };
    }

    /**
     * Tells whether an event is a new message about a vessel, so the open chat must reload (FR-48).
     *
     * @param event the event
     * @param vesselId the vessel of the open chat
     * @return {@code true} for a chat message about that vessel
     */
    public static boolean concerns(FleetEvent event, int vesselId) {
        return event.getType() == FleetEventType.CHAT_MESSAGE && event.getPayload() instanceof ChatMessage message
                && message.getVessel() != null && message.getVessel().getVesselId() == vesselId;
    }
}
