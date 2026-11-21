package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import java.time.LocalDateTime;

/** Incidents, help requests and chat messages for the Dispatcher's Incidents tab tests. */
final class CaseFixtures {

    static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 1, 8, 0);
    static final User DISPATCHER = user(20, "Dora Dispatcher", Role.DISPATCHER);
    static final User OPERATOR = user(30, "Omar Operator", Role.VESSEL_OPERATOR);

    private CaseFixtures() {
    }

    static User user(int id, String name, Role role) {
        User user = new User(name.toLowerCase().replace(' ', '.'), "hash", name, role);
        user.setUserId(id);
        return user;
    }

    static Incident incident(int id, Vessel vessel, IncidentType type, IncidentSeverity severity, IncidentStatus status,
            int minutesAfterT0) {
        Incident incident = new Incident(vessel, null, OPERATOR, type, "Engine failure", new GeoPoint(25, 55), severity);
        incident.setIncidentId(id);
        incident.setStatus(status);
        incident.setReportedAt(T0.plusMinutes(minutesAfterT0));
        return incident;
    }

    static AssistanceRequest request(int id, Vessel vessel, AssistanceType type, IncidentStatus status, int minutesAfterT0) {
        AssistanceRequest request = new AssistanceRequest(vessel, null, OPERATOR, type);
        request.setRequestId(id);
        request.setStatus(status);
        request.setCreatedAt(T0.plusMinutes(minutesAfterT0));
        return request;
    }

    static ChatMessage message(int id, Vessel vessel, User sender, String body, Incident incident, AssistanceRequest request) {
        ChatMessage message = new ChatMessage(vessel, sender, body);
        message.setMessageId(id);
        message.setSentAt(T0.plusMinutes(id));
        message.setIncident(incident);
        message.setAssistanceRequest(request);
        return message;
    }
}
