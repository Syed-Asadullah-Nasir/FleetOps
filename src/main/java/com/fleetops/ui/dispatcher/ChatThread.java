package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.ChatMessage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventType;
import java.util.List;

/** Chooses which chat messages the Dispatcher's chat shows (FR-48). */
public final class ChatThread {

    private ChatThread() {
    }

    /** Picks the messages to show. */
    public static List<ChatMessage> select(List<ChatMessage> history, CaseRow row, boolean allOfVessel) {
        if (allOfVessel) {
            return List.copyOf(history);
        }
        return history.stream().filter(m -> belongsTo(m, row)).toList();
    }

    /** Tells whether a message belongs to a record. */
    public static boolean belongsTo(ChatMessage message, CaseRow row) {
        return switch (row.kind()) {
            case INCIDENT -> message.getIncident() != null && message.getIncident().getIncidentId() == row.id();
            case HELP_REQUEST -> message.getAssistanceRequest() != null
                    && message.getAssistanceRequest().getRequestId() == row.id();
        };
    }

    /** Tells whether an event is a new message about a vessel, so the open chat must reload (FR-48). */
    public static boolean concerns(FleetEvent event, int vesselId) {
        return event.getType() == FleetEventType.CHAT_MESSAGE && event.getPayload() instanceof ChatMessage message
                && message.getVessel() != null && message.getVessel().getVesselId() == vesselId;
    }
}
