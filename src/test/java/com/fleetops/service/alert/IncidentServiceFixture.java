package com.fleetops.service.alert;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.IncidentRepository;
import com.fleetops.repository.UserRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;

/**
 * Shared set-up for the IncidentService tests: in-memory incidents, help requests and users on top of
 * the in-memory alerts of {@link AlertServiceFixture}; the real AlertService raises the alerts.
 */
abstract class IncidentServiceFixture extends AlertServiceFixture {

    static final User OTHER_DISPATCHER = new User("dora", "h", "Dora", com.fleetops.domain.enums.Role.DISPATCHER);

    IncidentRepository incidents;
    VesselRepository vessels;
    VoyageRepository voyages;
    UserRepository users;
    final List<Incident> storedIncidents = new ArrayList<>();
    final List<FleetEvent> incidentEvents = new ArrayList<>();
    IncidentService incidentService;

    @BeforeEach
    void setUpIncidentFixture() {
        OPERATOR.setUserId(30);
        DISPATCHER.setUserId(20);
        OTHER_DISPATCHER.setUserId(21);
        ADMIN.setUserId(10);
        incidents = mock(IncidentRepository.class);
        vessels = mock(VesselRepository.class);
        voyages = mock(VoyageRepository.class);
        users = mock(UserRepository.class);

        when(vessels.findByOperator(OPERATOR.getUserId())).thenReturn(vessel);
        when(voyages.findByVessel(anyInt())).thenReturn(List.of());
        when(users.findById(any())).thenAnswer(call -> {
            int id = call.getArgument(0);
            return java.util.stream.Stream.of(ADMIN, DISPATCHER, OTHER_DISPATCHER, OPERATOR)
                    .filter(u -> u.getUserId() == id).findFirst();
        });
        when(incidents.save(any(Incident.class))).thenAnswer(call -> {
            Incident incident = call.getArgument(0);
            if (incident.getIncidentId() == 0) {
                incident.setIncidentId(storedIncidents.size() + 1);
                storedIncidents.add(incident);
            } else {
                incident.setVersion(incident.getVersion() + 1);
            }
            return incident;
        });
        when(incidents.findById(any())).thenAnswer(call -> storedIncidents.stream()
                .filter(i -> i.getIncidentId() == call.<Integer>getArgument(0)).findFirst());
        when(incidents.findAll()).thenAnswer(call -> List.copyOf(storedIncidents));
        when(incidents.findByVessel(anyInt())).thenAnswer(call -> storedIncidents.stream()
                .filter(i -> i.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());
        when(requests.save(any(AssistanceRequest.class))).thenAnswer(call -> {
            AssistanceRequest request = call.getArgument(0);
            if (request.getRequestId() == 0) {
                request.setRequestId(storedRequests.size() + 1);
                storedRequests.add(request);
            } else {
                request.setVersion(request.getVersion() + 1);
            }
            return request;
        });
        when(requests.findById(any())).thenAnswer(call -> storedRequests.stream()
                .filter(r -> r.getRequestId() == call.<Integer>getArgument(0)).findFirst());
        when(requests.findAll()).thenAnswer(call -> List.copyOf(storedRequests));
        when(requests.findByVessel(anyInt())).thenAnswer(call -> storedRequests.stream()
                .filter(r -> r.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());

        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(event -> {
            if (event.getType() == FleetEventType.INCIDENT_REPORTED) {
                incidentEvents.add(event);
            }
        });
        incidentService = new IncidentService(incidents, requests, vessels, voyages, users, service, audit, work, publisher, auth);
    }

    /** Logs in as the given user. */
    void loginAs(User user) {
        when(auth.currentUser()).thenReturn(user);
    }

    /** A draft incident as the operator's form would send it. */
    static Incident incidentDraft(IncidentType type, IncidentSeverity severity, String description) {
        Incident draft = new Incident();
        draft.setIncidentType(type);
        draft.setSeverity(severity);
        draft.setDescription(description);
        return draft;
    }

    /** A draft help request, optionally linked to an incident. */
    static AssistanceRequest requestDraft(AssistanceType type, Incident incident) {
        AssistanceRequest draft = new AssistanceRequest();
        draft.setAssistanceType(type);
        draft.setIncident(incident);
        return draft;
    }

    /** Reports an incident as the operator and switches back to the Dispatcher. */
    Incident reportAsOperator(IncidentType type, IncidentSeverity severity) {
        loginAs(OPERATOR);
        Incident saved = incidentService.reportIncident(incidentDraft(type, severity, "Engine failure"));
        loginAs(DISPATCHER);
        return saved;
    }

    /** Sends a help request as the operator and switches back to the Dispatcher. */
    AssistanceRequest requestAsOperator(AssistanceType type) {
        loginAs(OPERATOR);
        AssistanceRequest saved = incidentService.requestAssistance(requestDraft(type, null));
        loginAs(DISPATCHER);
        return saved;
    }

    Optional<com.fleetops.domain.model.Alert> alertStartingWith(String prefix) {
        return storedAlerts.stream().filter(a -> a.getMessage().startsWith(prefix)).findFirst();
    }
}
