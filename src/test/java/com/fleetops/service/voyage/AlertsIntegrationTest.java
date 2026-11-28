package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AlertRule;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateAssistanceRequestRepository;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.alert.AlertService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.FleetFile;
import com.fleetops.service.fleet.FleetFileReader;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.fleet.RestrictedAreaService;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Alerts end to end on the real schema (H2) with the TA's adjusted fleet data: VoyageService,
 * ConflictDetectionService and RestrictedAreaService connected through one event publisher, as the
 * application wires them.
 */
@Tag("integration")
class AlertsIntegrationTest {

    private static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 1, 8, 0);

    private final TestDatabase db = TestDatabase.get();
    private HibernateAlertRepository alertRepository;
    private HibernateAuditLogRepository auditLog;
    private HibernateRestrictedAreaRepository areas;
    private User admin;
    private User dispatcher;
    private AuthService auth;
    private final Map<String, Port> ports = new HashMap<>();
    private Vessel vessel;
    private AlertService alerts;
    private VoyageService voyages;
    private RestrictedAreaService zones;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(dispatcher);

        HibernatePortRepository portRepository = new HibernatePortRepository(db.sessionFactory());
        HibernateVesselRepository vesselRepository = new HibernateVesselRepository(db.sessionFactory());
        HibernateVoyageRepository voyageRepository = new HibernateVoyageRepository(db.sessionFactory());
        alertRepository = new HibernateAlertRepository(db.sessionFactory());
        auditLog = new HibernateAuditLogRepository(db.sessionFactory());
        areas = new HibernateRestrictedAreaRepository(db.sessionFactory());
        JdbcSettingsRepository settings = new JdbcSettingsRepository(db.databaseManager());

        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        portRepository.saveNavigableArea(new NavigableArea("Gulf", file.water()));
        for (FleetFile.PortRecord record : file.ports()) {
            ports.put(record.code(), portRepository.save(new Port(record.code(), record.name(), null, record.position())));
        }
        FleetFile.VesselRecord mv1 = file.vessels().get(0);
        // At Doha, where every voyage of these tests starts: a voyage starts where the vessel is (origin rule).
        Vessel candidate = new Vessel(mv1.code(), mv1.name(), mv1.cargoType(), 10_000, mv1.fuelT(), 0.5, mv1.speedKnots(),
                ports.get("DOH-1").getLocation());
        candidate.setFuelBurnPerNm(null);
        vessel = vesselRepository.save(candidate);

        HibernateUnitOfWork work = new HibernateUnitOfWork(db.sessionFactory());
        FleetEventPublisher publisher = new FleetEventPublisher();
        AuditService audit = new AuditService(auditLog, auth);
        PositionCheck positions = new PositionCheck(settings);
        RoutingService routing = new RoutingService(areas, portRepository, positions, auth);
        alerts = new AlertService(alertRepository, settings, new HibernateAssistanceRequestRepository(db.sessionFactory()),
                audit, work, publisher, auth);
        voyages = new VoyageService(voyageRepository, vesselRepository, portRepository, routing, new FuelService(settings, auth),
                audit, positions, work, publisher, auth);
        ConflictDetectionService conflicts = new ConflictDetectionService(alerts, areas, voyageRepository, vesselRepository, routing,
                new DiversionAdvisor(routing, portRepository, new FuelService(settings, auth)));
        zones = new RestrictedAreaService(areas, vesselRepository, auth, publisher, audit, work);
        publisher.subscribe(voyages);
        publisher.subscribe(conflicts);
    }

    private static List<GeoPoint> hormuz() {
        return List.of(new GeoPoint(26.2, 56.3), new GeoPoint(26.8, 56.3), new GeoPoint(26.8, 56.6), new GeoPoint(26.2, 56.6));
    }

    private RestrictedArea createHormuzZoneAsAdmin() {
        when(auth.currentUser()).thenReturn(admin);
        RestrictedArea zone = zones.createArea("Hormuz Red Zone", "Naval blockade", RiskLevel.HIGH, hormuz(), true);
        when(auth.currentUser()).thenReturn(dispatcher);
        return zone;
    }

    private List<Alert> stored(AlertType type) {
        return alertRepository.findByVessel(vessel.getVesselId()).stream().filter(a -> a.getType() == type).toList();
    }

    @Test
    void planningThroughABlockedStraitRaisesAStoredCriticalAlert() {
        createHormuzZoneAsAdmin();

        Voyage voyage = voyages.planVoyage(vessel.getVesselId(), ports.get("DOH-1").getPortId(), ports.get("MCT-1").getPortId(), DEPARTURE);

        assertEquals(RouteStatus.NO_ROUTE, voyage.getRouteStatus());
        List<Alert> noRoute = stored(AlertType.NO_ROUTE);
        assertEquals(1, noRoute.size());
        assertEquals(AlertSeverity.CRITICAL, noRoute.get(0).getSeverity());
        assertEquals(AlertStatus.OPEN, noRoute.get(0).getStatus());
        assertEquals(voyage.getVoyageId(), noRoute.get(0).getVoyage().getVoyageId());
        assertTrue(noRoute.get(0).getMessage().contains(RoutingService.CAUSE_BLOCKED), noRoute.get(0).getMessage());
    }

    @Test
    void deactivatingTheZoneRecalculatesTheVoyageAndAutoResolvesTheAlert() {
        RestrictedArea zone = createHormuzZoneAsAdmin();
        Voyage voyage = voyages.planVoyage(vessel.getVesselId(), ports.get("DOH-1").getPortId(), ports.get("MCT-1").getPortId(), DEPARTURE);
        assertEquals(1, stored(AlertType.NO_ROUTE).size());

        when(auth.currentUser()).thenReturn(admin);
        zones.setActive(zone.getAreaId(), false, true);

        Alert alert = stored(AlertType.NO_ROUTE).get(0);
        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertEquals(AlertService.AUTO_RESOLVED, alert.getResolutionNote());
        assertEquals(RouteStatus.ROUTED, new HibernateVoyageRepository(db.sessionFactory())
                .findById(voyage.getVoyageId()).orElseThrow().getRouteStatus());
    }

    @Test
    void reactivatingTheZoneRaisesANewAlertAndKeepsTheOldOneInTheHistory() {
        RestrictedArea zone = createHormuzZoneAsAdmin();
        voyages.planVoyage(vessel.getVesselId(), ports.get("DOH-1").getPortId(), ports.get("MCT-1").getPortId(), DEPARTURE);
        when(auth.currentUser()).thenReturn(admin);
        zones.setActive(zone.getAreaId(), false, true);

        zones.setActive(zone.getAreaId(), true, true);

        List<Alert> history = stored(AlertType.NO_ROUTE);
        assertEquals(2, history.size());
        assertEquals(1, history.stream().filter(a -> a.getStatus() == AlertStatus.OPEN).count());
    }

    @Test
    void aDispatcherAcknowledgesAndResolvesWithAuditAndAStaleCopyIsRejected() {
        createHormuzZoneAsAdmin();
        voyages.planVoyage(vessel.getVesselId(), ports.get("DOH-1").getPortId(), ports.get("MCT-1").getPortId(), DEPARTURE);
        Alert seen = stored(AlertType.NO_ROUTE).get(0);

        alerts.acknowledge(seen.getAlertId(), seen.getVersion(), "Holding the vessel");

        assertThrows(ConcurrentUpdateException.class, () -> alerts.resolve(seen.getAlertId(), seen.getVersion(), "stale"));
        Alert fresh = alertRepository.findById(seen.getAlertId()).orElseThrow();
        assertEquals(AlertStatus.ACKNOWLEDGED, fresh.getStatus());
        assertEquals("dina", fresh.getHandledBy().getUsername());

        alerts.resolve(fresh.getAlertId(), fresh.getVersion(), "Diverted instead");

        Alert resolved = alertRepository.findById(seen.getAlertId()).orElseThrow();
        assertEquals("Acknowledged: Holding the vessel; Resolved: Diverted instead", resolved.getResolutionNote());
        List<AuditLog> audit = auditLog.findByEntity(AuditEntityType.ALERT, seen.getAlertId());
        assertEquals(List.of("ACKNOWLEDGE", "RESOLVE"), audit.stream().map(AuditLog::getAction).toList());
    }

    @Test
    void alertRulesAreStoredAndAppliedToNewAlerts() {
        when(auth.currentUser()).thenReturn(admin);
        alerts.updateRule(AlertType.NO_ROUTE, false, AlertSeverity.WARNING, null);
        alerts.updateRule(AlertType.APPROACHING_RESTRICTED_AREA, true, AlertSeverity.WARNING, 20.0);

        AlertRule approach = alerts.listRules().stream()
                .filter(r -> r.getAlertType() == AlertType.APPROACHING_RESTRICTED_AREA).findFirst().orElseThrow();
        assertEquals(20.0, approach.getThreshold());
        createHormuzZoneAsAdmin();
        voyages.planVoyage(vessel.getVesselId(), ports.get("DOH-1").getPortId(), ports.get("MCT-1").getPortId(), DEPARTURE);
        assertTrue(stored(AlertType.NO_ROUTE).isEmpty(), "the type is disabled");
    }
}
