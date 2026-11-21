package com.fleetops.service.alert;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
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

/**
 * Text messages between Dispatchers and the Vessel Operator of a vessel (FR-48).
 *
 * <p>Each message is stored with its sender and time, for one vessel and optionally in the context of
 * one incident or one help request of that vessel. A Dispatcher may use the chat of any vessel; a Vessel
 * Operator only the chat of the vessel the account is linked to (FR-48, NFR-11). The sender is always the
 * logged-in user. Each new message is announced with a {@link FleetEventType#CHAT_MESSAGE} event whose
 * payload is the {@link ChatMessage}.
 */
public class ChatService {

    /** Longest message accepted. */
    public static final int MAX_MESSAGE_LENGTH = 2000;

    private final ChatRepository chats;
    private final VesselRepository vessels;
    private final IncidentRepository incidents;
    private final AssistanceRequestRepository requests;
    private final FleetEventPublisher events;
    private final AuthService auth;

    /**
     * Creates the service.
     *
     * @param chats where messages are stored
     * @param vessels finds vessels and the vessel of an operator
     * @param incidents finds the incident a message belongs to
     * @param requests finds the help request a message belongs to
     * @param events told about new messages
     * @param auth tells who is logged in
     */
    public ChatService(ChatRepository chats, VesselRepository vessels, IncidentRepository incidents,
            AssistanceRequestRepository requests, FleetEventPublisher events, AuthService auth) {
        this.chats = Objects.requireNonNull(chats, "chats");
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.incidents = Objects.requireNonNull(incidents, "incidents");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.events = Objects.requireNonNull(events, "events");
        this.auth = Objects.requireNonNull(auth, "auth");
    }

    /**
     * Sends a message about a vessel (FR-48). The sender is the logged-in user.
     *
     * @param vesselId the vessel the message is about
     * @param body the text, required
     * @param incidentId the incident the message belongs to, or {@code null}
     * @param requestId the help request the message belongs to, or {@code null}; not together with an incident
     * @return the saved message
     * @throws AccessDeniedException if the current user is neither a Dispatcher nor the operator of this vessel
     * @throws ValidationException if the vessel, incident or request does not exist or does not belong to
     *         the vessel, both an incident and a request are given, or the text is missing or too long
     */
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

    /**
     * Returns all messages of a vessel, oldest first (FR-48). Messages that belong to an incident or help
     * request say so through {@link ChatMessage#getIncident()} and {@link ChatMessage#getAssistanceRequest()}.
     *
     * @param vesselId the vessel
     * @return the messages, possibly empty
     * @throws AccessDeniedException if the current user is neither a Dispatcher nor the operator of this vessel
     * @throws ValidationException if the vessel does not exist
     */
    public List<ChatMessage> history(int vesselId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.VESSEL_OPERATOR);
        accessibleVessel(user, vesselId);
        return chats.findByVessel(vesselId);
    }

    /**
     * Returns the messages saved after a given one that the current user may see, oldest first. The change
     * poller uses it to announce messages written in another window (FR-43, NFR-02). A Dispatcher gets the
     * messages of every vessel, an operator only those of the assigned vessel (FR-48).
     *
     * @param messageId the id of the last message already seen; 0 returns every message
     * @return the newer messages, possibly empty
     * @throws AccessDeniedException if the current user is neither a Dispatcher nor a Vessel Operator
     */
    public List<ChatMessage> messagesAfter(int messageId) {
        User user = AccessControl.requireRole(auth.currentUser(), Role.DISPATCHER, Role.VESSEL_OPERATOR);
        List<ChatMessage> newer = chats.findAfter(messageId);
        if (user.hasRole(Role.DISPATCHER)) {
            return newer;
        }
        Vessel own = vessels.findByOperator(user.getUserId());
        return own == null ? List.of() : newer.stream().filter(m -> m.getVessel().getVesselId() == own.getVesselId()).toList();
    }

    /** The vessel the user may chat about: any vessel for a Dispatcher, only the own one for an operator. */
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
