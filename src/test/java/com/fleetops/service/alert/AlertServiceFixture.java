package com.fleetops.service.alert;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;

/** Shared set-up for the AlertService tests: in-memory alerts, rules and help requests. */
abstract class AlertServiceFixture {

    static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);
    static final User OPERATOR = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);

    Vessel vessel;
    Vessel otherVessel;
    Voyage voyage;
    RestrictedArea zone;

    AlertRepository alertRepository;
    SettingsRepository settings;
    AssistanceRequestRepository requests;
    AuditService audit;
    UnitOfWork work;
    AuthService auth;
    final List<Alert> storedAlerts = new ArrayList<>();
    final List<AlertRule> storedRules = new ArrayList<>();
    final List<com.fleetops.domain.model.AssistanceRequest> storedRequests = new ArrayList<>();
    final List<FleetEvent> published = new ArrayList<>();
    AlertService service;

    @BeforeEach
    void setUpFixture() {
        vessel = new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, new GeoPoint(25, 55));
        vessel.setVesselId(1);
        otherVessel = new Vessel("V-2", "Borealis", "Tanker", 9000, 5000, 0.5, 14, new GeoPoint(26, 53));
        otherVessel.setVesselId(2);
        Port port = new Port("P-1", "Port", null, new GeoPoint(25.5, 55.5));
        voyage = new Voyage(vessel, port, port, DISPATCHER, LocalDateTime.of(2026, 12, 1, 8, 0));
        voyage.setVoyageId(5);
        zone = new RestrictedArea("Reef", null, RiskLevel.HIGH, ADMIN,
                List.of(new GeoPoint(24, 54), new GeoPoint(24, 55), new GeoPoint(25, 55), new GeoPoint(25, 54)));
        zone.setAreaId(3);

        alertRepository = mock(AlertRepository.class);
        settings = mock(SettingsRepository.class);
        requests = mock(AssistanceRequestRepository.class);
        audit = mock(AuditService.class);
        work = mock(UnitOfWork.class);
        auth = mock(AuthService.class);

        when(auth.currentUser()).thenReturn(DISPATCHER);
        when(work.inTransaction(any())).thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();   // the mocked transaction "commits" at once
            return null;
        }).when(work).afterCommit(any());
        when(settings.getRules()).thenAnswer(call -> List.copyOf(storedRules));
        doAnswer(call -> {
            AlertRule rule = call.getArgument(0);
            if (rule.getRuleId() == 0) {
                rule.setRuleId(storedRules.size() + 1);
                storedRules.add(rule);
            }
            return null;
        }).when(settings).saveRule(any(AlertRule.class));
        when(alertRepository.save(any(Alert.class))).thenAnswer(call -> {
            Alert alert = call.getArgument(0);
            if (alert.getAlertId() == 0) {
                alert.setAlertId(storedAlerts.size() + 1);
                storedAlerts.add(alert);
            } else {
                alert.setVersion(alert.getVersion() + 1);   // like the optimistic-locking version column
            }
            return alert;
        });
        when(alertRepository.findById(any())).thenAnswer(call -> storedAlerts.stream()
                .filter(a -> a.getAlertId() == call.<Integer>getArgument(0)).findFirst());
        when(alertRepository.findAll()).thenAnswer(call -> List.copyOf(storedAlerts));
        when(alertRepository.findOpen()).thenAnswer(call -> storedAlerts.stream()
                .filter(a -> a.getStatus() != AlertStatus.RESOLVED).toList());
        when(alertRepository.findByVessel(anyInt())).thenAnswer(call -> storedAlerts.stream()
                .filter(a -> a.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());
        when(requests.findOpen()).thenAnswer(call -> List.copyOf(storedRequests));

        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        service = new AlertService(alertRepository, settings, requests, audit, work, publisher, auth);
    }

    /** A new alert of a type for the fixture vessel, without voyage or area. */
    Alert alert(AlertType type) {
        return new Alert(type, AlertSeverity.INFORMATION, "Something about " + type, vessel);
    }

    /** Raises an alert and returns the saved one. */
    Alert raised(Alert alert) {
        return service.raise(alert).orElseThrow();
    }

    Optional<Alert> stored(int alertId) {
        return storedAlerts.stream().filter(a -> a.getAlertId() == alertId).findFirst();
    }
}
