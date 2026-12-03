package com.fleetops.service.alert;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.ChatRepository;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import java.util.List;
import java.util.Objects;

/** Text messages between Dispatchers and the Vessel Operator of a vessel (FR-48). */
public class ChatService {

    public static final int MAX_MESSAGE_LENGTH = 2000;

    private final ChatRepository chats;
    private final VesselRepository vessels;
    private final IncidentRepository incidents;
    private final AssistanceRequestRepository requests;
    private final FleetEventPublisher events;
    private final AuthService auth;

    /** Creates the service. */
    public ChatService(ChatRepository chats, VesselRepository vessels, IncidentRepository incidents,
            AssistanceRequestRepository requests, FleetEventPublisher events, AuthService auth) {
        this.chats = Objects.requireNonNull(chats, "chats");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /** Sends a message about a vessel (FR-48). */
    public ChatMessage send(int vesselId, String body, Integer incidentId, Integer requestId) {
        User sender = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.VESSEL_OPERATOR);
        Vessel vessel = accessibleVessel(sender, vesselId);
        String text = Texts.required(body, "body", "The message", MAX_MESSAGE_LENGTH);
        if (incidentId != null && requestId != null) {
            throw new ValidationException("incidentId", "A message belongs to an incident or to a help request, not both.");
        }
        ChatMessage message = new ChatMessage(vessel, sender, text);
        if (incidentId != null) {
            message.setIncident(incidents.findById(incidentId)
                    .filter(i -> i.getVessel().getVesselId() == vesselId)
                    .orElseThrow(() -> new ValidationException("incidentId", "That incident was not found for this vessel.")));
        }
        if (requestId != null) {
            message.setAssistanceRequest(requests.findById(requestId)
                    .filter(r -> r.getVessel().getVesselId() == vesselId)
                    .orElseThrow(() -> new ValidationException("requestId", "That help request was not found for this vessel.")));
        }
        ChatMessage saved = chats.save(message);
        events.publish(new FleetEvent(FleetEventType.CHAT_MESSAGE, saved));
        return saved;
    }

    /** Returns all messages of a vessel, oldest first (FR-48). */
    public List<ChatMessage> history(int vesselId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.VESSEL_OPERATOR);
        accessibleVessel(user, vesselId);
        return chats.findByVessel(vesselId);
    }

    /** Returns the messages saved after a given one that the current user may see, oldest first. */
    public List<ChatMessage> messagesAfter(int messageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.VESSEL_OPERATOR);
        List<ChatMessage> newer = chats.findAfter(messageId);
        if (user.hasRole(Role.DISPATCHER)) {
            return newer;
        }
        Vessel own = vessels.findByOperator(user.getUserId());
        return own == null ? List.of() : newer.stream().filter(m -> m.getVessel().getVesselId() == own.getVesselId()).toList();
    }

    private Vessel accessibleVessel(User user, int vesselId) {
        if (user.hasRole(Role.VESSEL_OPERATOR)) {
            Vessel own = vessels.findByOperator(user.getUserId());
            if (own == null || own.getVesselId() != vesselId) {
                throw new AccessDeniedException("You can only use the chat of your own vessel.");
            }
            return own;
        }
        return vessels.findById(vesselId)
                .orElseThrow(() -> new ValidationException("vesselId", "The vessel no longer exists. Please reload the list."));
    }
}
