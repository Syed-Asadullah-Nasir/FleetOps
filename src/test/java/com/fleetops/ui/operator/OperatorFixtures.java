package com.fleetops.ui.operator;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import java.time.LocalDateTime;
import java.util.List;

/** Test data for the Operator screen tests. */
final class OperatorFixtures {

    static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 1, 8, 0);
    static final Port DOHA = port(1, "Doha", 25.29, 51.53);
    static final Port MUSCAT = port(2, "Muscat", 23.61, 58.59);
    static final User OPERATOR = user(30, "omar", "Omar Operator", Role.VESSEL_OPERATOR);
    static final User DISPATCHER = user(20, "dina", "Dina Dispatcher", Role.DISPATCHER);

    private OperatorFixtures() {
    }

    static User user(int id, String username, String fullName, Role role) {
        User user = new User(username, "h", fullName, role);
        user.setUserId(id);
        return user;
    }

    static Port port(int id, String name, double lat, double lng) {
        Port port = new Port("P-" + id, name, null, new GeoPoint(lat, lng));
        port.setPortId(id);
        return port;
    }

    static Vessel vessel(int id) {
        Vessel vessel = new Vessel("MV-" + id, "Iris " + id, "Crude oil", 9000, 7200, 0.5, 13, new GeoPoint(28.2, 50.3));
        vessel.setVesselId(id);
        vessel.setHeading(175);
        vessel.setOperator(OPERATOR);
        return vessel;
    }

    static Voyage voyage(Vessel vessel, VoyageStatus status, RouteStatus route) {
        Voyage voyage = new Voyage(vessel, DOHA, MUSCAT, null, DEPARTURE);
        voyage.setVoyageId(12);
        voyage.setStatus(status);
        voyage.setRouteStatus(route);
        if (route != RouteStatus.NO_ROUTE) {
            voyage.setDistanceNm(322.0);
            voyage.setEta(DEPARTURE.plusHours(20));
        }
        return voyage;
    }

    static PortMark portMark(Port port) {
        return new PortMark(port.getPortId(), port.getCode(), port.getName(), port.getLocation());
    }

    /** The vessel as the map shows it. */
    static VesselMark mark(Vessel vessel, VesselState state, PortMark atPort, Port destination, VoyageStatus voyage,
            boolean lowFuel) {
        return new VesselMark(vessel.getVesselId(), vessel.getCode(), vessel.getName(), vessel.getPosition(), 13, 175,
                vessel.getFuelCurrentT(), VesselStatus.ON_VOYAGE, state, destination == null ? null : destination.getPortId(),
                destination == null ? null : destination.getName(), voyage, List.of(), atPort, lowFuel, null);
    }

    static Incident incident(int id, Vessel vessel, IncidentType type, IncidentSeverity severity, IncidentStatus status,
            String response) {
        Incident incident = new Incident(vessel, null, OPERATOR, type, "Engine vibration", vessel.getPosition(), severity);
        incident.setIncidentId(id);
        incident.setStatus(status);
        incident.setResponse(response);
        incident.setReportedAt(LocalDateTime.of(2026, 11, 8, 11, 50));
        return incident;
    }

    static AssistanceRequest request(int id, Vessel vessel, AssistanceType type, IncidentStatus status, String response) {
        AssistanceRequest request = new AssistanceRequest(vessel, null, OPERATOR, type);
        request.setRequestId(id);
        request.setStatus(status);
        request.setResponse(response);
        request.setCreatedAt(LocalDateTime.of(2026, 11, 8, 11, 52));
        return request;
    }

    static ChatMessage message(int id, Vessel vessel, User sender, String body) {
        ChatMessage message = new ChatMessage(vessel, sender, body);
        message.setMessageId(id);
        message.setSentAt(LocalDateTime.of(2026, 11, 8, 11, 54));
        return message;
    }

    static MapSnapshot snapshotWith(VesselMark... marks) {
        return new MapSnapshot(List.of(), List.of(), List.of(marks), List.of(), List.of());
    }
}
