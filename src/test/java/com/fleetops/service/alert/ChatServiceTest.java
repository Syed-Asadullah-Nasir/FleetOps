package com.fleetops.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.ChatRepository;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.service.auth.AuthService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Chat between Dispatchers and the operator of a vessel (FR-48, NFR-11). */
@Tag("unit")
class ChatServiceTest {

    private static final User ADMIN = user("ada", Role.ADMINISTRATOR, 10);
    private static final User DISPATCHER = user("dina", Role.DISPATCHER, 20);
    private static final User OPERATOR = user("omar", Role.VESSEL_OPERATOR, 30);
    private static final User OTHER_OPERATOR = user("olga", Role.VESSEL_OPERATOR, 31);

    private final List<ChatMessage> stored = new ArrayList<>();
    private final List<FleetEvent> published = new ArrayList<>();
    private Vessel vessel;
    private Vessel otherVessel;
    private Incident incident;
    private AssistanceRequest request;
    private IncidentRepository incidents;
    private AssistanceRequestRepository requests;
    private ChatRepository chats;
    private AuthService auth;
    private ChatService service;

    private static User user(String name, Role role, int id) {
        User user = new User(name, "h", name, role);
        user.setUserId(id);
        return user;
    }

    @BeforeEach
    void setUp() {
        vessel = new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, new GeoPoint(25, 55));
        vessel.setVesselId(1);
        otherVessel = new Vessel("V-2", "Borealis", "Tanker", 9000, 5000, 0.5, 14, new GeoPoint(26, 53));
        otherVessel.setVesselId(2);
        incident = new Incident(vessel, null, OPERATOR, IncidentType.MECHANICAL, "Engine", new GeoPoint(25, 55), IncidentSeverity.HIGH);
        incident.setIncidentId(7);
        request = new AssistanceRequest(vessel, null, OPERATOR, AssistanceType.TOWING);
        request.setRequestId(8);

        chats = mock(ChatRepository.class);
        VesselRepository vessels = mock(VesselRepository.class);
        incidents = mock(IncidentRepository.class);
        requests = mock(AssistanceRequestRepository.class);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(DISPATCHER);
        when(vessels.findById(any())).thenAnswer(call -> {
            int id = call.getArgument(0);
            return id == 1 ? Optional.of(vessel) : id == 2 ? Optional.of(otherVessel) : Optional.empty();
        });
        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(vessel);
        when(vessels.findByOperator(OTHER_OPERATOR.getUserId())).thenReturn(otherVessel);
        when(incidents.findById(7)).thenReturn(Optional.of(incident));
        when(requests.findById(8)).thenReturn(Optional.of(request));
        when(chats.save(any(ChatMessage.class))).thenAnswer(call -> {
            ChatMessage message = call.getArgument(0);
            message.setMessageId(stored.size() + 1);
            stored.add(message);
            return message;
        });
        when(chats.findByVessel(anyInt())).thenAnswer(call -> stored.stream()
                .filter(m -> m.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());
        when(chats.findAfter(anyInt())).thenAnswer(call -> stored.stream()
                .filter(m -> m.getMessageId() > call.<Integer>getArgument(0)).toList());
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        service = new ChatService(chats, vessels, incidents, requests, publisher, auth);
    }

    private static void assertField(String field, Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    @Test
    void aDispatcherSendsAMessageToAnyVessel() {
        ChatMessage message = service.send(2, "  Please report your position  ", null, null);

        assertEquals("Please report your position", message.getBody());
        assertSame(DISPATCHER, message.getSender());
        assertSame(otherVessel, message.getVessel());
        assertTrue(message.getSentAt() != null);
        assertNull(message.getIncident());
        assertNull(message.getAssistanceRequest());
    }

    @Test
    void anOperatorSendsAMessageOnTheirOwnVesselAndIsTheSender() {
        when(auth.currentUser()).thenReturn(OPERATOR);

        ChatMessage message = service.send(1, "Engine restarted", null, null);

        assertSame(OPERATOR, message.getSender());
        assertSame(vessel, message.getVessel());
    }

    @Test
    void aMessageCanBelongToAnIncidentOrAHelpRequestOfTheVessel() {
        ChatMessage aboutIncident = service.send(1, "About the engine", 7, null);
        ChatMessage aboutRequest = service.send(1, "About the tug", null, 8);

        assertSame(incident, aboutIncident.getIncident());
        assertNull(aboutIncident.getAssistanceRequest());
        assertSame(request, aboutRequest.getAssistanceRequest());
        assertNull(aboutRequest.getIncident());
    }

    // --- messages after one, for the change poller (FR-43, FR-48, NFR-11) ----------------------------

    private void aMessageOnEachVessel() {
        service.send(1, "to Aurora", null, null);
        service.send(2, "to Borealis", null, null);
        service.send(1, "to Aurora again", null, null);
    }

    @Test
    void aDispatcherGetsTheNewerMessagesOfEveryVessel() {
        aMessageOnEachVessel();

        assertEquals(List.of("to Borealis", "to Aurora again"),
                service.messagesAfter(1).stream().map(ChatMessage::getBody).toList());
        assertEquals(3, service.messagesAfter(0).size());
        assertTrue(service.messagesAfter(3).isEmpty());
    }

    @Test
    void anOperatorGetsOnlyTheNewerMessagesOfTheOwnVessel() {
        aMessageOnEachVessel();
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertEquals(List.of("to Aurora", "to Aurora again"),
                service.messagesAfter(0).stream().map(ChatMessage::getBody).toList());

        when(auth.currentUser()).thenReturn(OTHER_OPERATOR);
        assertEquals(List.of("to Borealis"), service.messagesAfter(0).stream().map(ChatMessage::getBody).toList());
    }

    @Test
    void anOperatorWithoutAVesselGetsNothingAndAdministratorsAndGuestsAreRefused() {
        aMessageOnEachVessel();
        User unlinked = user("uma", Role.VESSEL_OPERATOR, 99);
        when(auth.currentUser()).thenReturn(unlinked);
        assertTrue(service.messagesAfter(0).isEmpty());

        when(auth.currentUser()).thenReturn(ADMIN);
        assertThrows(AccessDeniedException.class, () -> service.messagesAfter(0));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.messagesAfter(0));
    }

    @Test
    void aMessageCannotBelongToBoth() {
        assertField("incidentId", () -> service.send(1, "x", 7, 8));
        assertTrue(stored.isEmpty());
    }

    @Test
    void theContextMustExistAndBelongToTheSameVessel() {
        assertField("incidentId", () -> service.send(2, "x", 7, null));
        assertField("requestId", () -> service.send(2, "x", null, 8));
        assertField("incidentId", () -> service.send(1, "x", 99, null));
        assertField("requestId", () -> service.send(1, "x", null, 99));
        assertTrue(stored.isEmpty());
        assertTrue(published.isEmpty());
    }

    @Test
    void theMessageIsRequiredAndLimitedInLength() {
        assertField("body", () -> service.send(1, null, null, null));
        assertField("body", () -> service.send(1, "   ", null, null));
        assertField("body", () -> service.send(1, "x".repeat(ChatService.MAX_MESSAGE_LENGTH + 1), null, null));
        verify(chats, never()).save(any());
    }

    @Test
    void anUnknownVesselIsRejectedForADispatcher() {
        assertField("vesselId", () -> service.send(99, "x", null, null));
        assertField("vesselId", () -> service.history(99));
    }

    @Test
    void aNewMessageIsAnnounced() {
        ChatMessage message = service.send(1, "Hello", null, null);

        assertEquals(1, published.size());
        assertEquals(FleetEventType.CHAT_MESSAGE, published.get(0).getType());
        assertSame(message, published.get(0).getPayload());
    }

    // --- history and access (FR-48, NFR-11) ----------------------------------------------------------

    @Test
    void historyReturnsTheMessagesOfOneVesselOnly() {
        service.send(1, "First", null, null);
        service.send(2, "Elsewhere", null, null);
        service.send(1, "Second", null, null);

        assertEquals(List.of("First", "Second"), service.history(1).stream().map(ChatMessage::getBody).toList());
        assertEquals(List.of("Elsewhere"), service.history(2).stream().map(ChatMessage::getBody).toList());
    }

    @Test
    void anOperatorSeesOnlyTheMessagesOfTheAssignedVessel() {
        service.send(1, "For Aurora", null, null);
        service.send(2, "For Borealis", null, null);
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertEquals(List.of("For Aurora"), service.history(1).stream().map(ChatMessage::getBody).toList());
        assertThrows(AccessDeniedException.class, () -> service.history(2));
        when(auth.currentUser()).thenReturn(OTHER_OPERATOR);
        assertThrows(AccessDeniedException.class, () -> service.history(1));
    }

    @Test
    void anOperatorCannotSendOnAnotherVessel() {
        when(auth.currentUser()).thenReturn(OPERATOR);

        assertThrows(AccessDeniedException.class, () -> service.send(2, "x", null, null));
        assertTrue(stored.isEmpty());
    }

    @Test
    void anOperatorWithoutAVesselHasNoChat() {
        User unlinked = user("uma", Role.VESSEL_OPERATOR, 32);
        when(auth.currentUser()).thenReturn(unlinked);

        assertThrows(AccessDeniedException.class, () -> service.send(1, "x", null, null));
        assertThrows(AccessDeniedException.class, () -> service.history(1));
    }

    @Test
    void administratorsAndAnonymousUsersHaveNoChat() {
        when(auth.currentUser()).thenReturn(ADMIN);
        assertThrows(AccessDeniedException.class, () -> service.send(1, "x", null, null));
        assertThrows(AccessDeniedException.class, () -> service.history(1));

        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.send(1, "x", null, null));
        assertThrows(AuthenticationException.class, () -> service.history(1));
    }
}
