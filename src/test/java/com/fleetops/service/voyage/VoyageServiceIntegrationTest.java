package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAuditLogRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateRestrictedAreaRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.FleetFile;
import com.fleetops.service.fleet.FleetFileReader;
import com.fleetops.service.fleet.PositionCheck;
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
 * VoyageService on the real Hibernate repositories, one real transaction per action (H2, real schema),
 * with the TA's adjusted fleet data.
 */
@Tag("integration")
class VoyageServiceIntegrationTest {

    private static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 1, 8, 0);

    /** A red zone over the narrowest part of the Strait of Hormuz, reaching the land on both sides. */
    private static List<GeoPoint> hormuz() {
        return List.of(new GeoPoint(26.2, 56.3), new GeoPoint(26.8, 56.3), new GeoPoint(26.8, 56.6), new GeoPoint(26.2, 56.6));
    }

    private final TestDatabase db = TestDatabase.get();
    private HibernateVoyageRepository voyages;
    private HibernateVesselRepository vessels;
    private HibernatePortRepository ports;
    private HibernateRestrictedAreaRepository areas;
    private HibernateAuditLogRepository auditLog;
    private User dispatcher;
    private AuthService auth;
    private final Map<String, Port> portsByCode = new HashMap<>();
    private Vessel mv1Vessel;
    private final List<FleetEvent> published = new ArrayList<>();

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        voyages = new HibernateVoyageRepository(db.sessionFactory());
        vessels = new HibernateVesselRepository(db.sessionFactory());
        ports = new HibernatePortRepository(db.sessionFactory());
        areas = new HibernateRestrictedAreaRepository(db.sessionFactory());
        auditLog = new HibernateAuditLogRepository(db.sessionFactory());
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(dispatcher);

        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        ports.saveNavigableArea(new NavigableArea("Gulf", file.water()));
        for (FleetFile.PortRecord record : file.ports()) {
            portsByCode.put(record.code(), ports.save(new Port(record.code(), record.name(), null, record.position())));
        }
        FleetFile.VesselRecord mv1 = file.vessels().get(0);
        Vessel vessel = new Vessel(mv1.code(), mv1.name(), mv1.cargoType(), 10_000, mv1.fuelT(), 0.5, mv1.speedKnots(), mv1.position());
        vessel.setFuelBurnPerNm(null);
        mv1Vessel = vessels.save(vessel);
    }

    private VoyageService service(com.fleetops.repository.VoyageRepository voyageRepository) {
        JdbcSettingsRepository settings = new JdbcSettingsRepository(db.databaseManager());
        PositionCheck positions = new PositionCheck(settings);
        RoutingService routing = new RoutingService(areas, ports, positions, auth);
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        return new VoyageService(voyageRepository, vessels, ports, routing, new FuelService(settings, auth),
                new AuditService(auditLog, auth), positions, new HibernateUnitOfWork(db.sessionFactory()), publisher, auth);
    }

    private VoyageService service() {
        return service(voyages);
    }

    private int port(String code) {
        return portsByCode.get(code).getPortId();
    }

    /** Puts MV-1 at a port, where a voyage from that port must start (origin rule), and returns the port's id. */
    private int at(String code) {
        mv1Vessel.setPosition(portsByCode.get(code).getLocation());
        mv1Vessel = vessels.save(mv1Vessel);
        return port(code);
    }

    private void activateHormuzZone() {
        areas.save(new RestrictedArea("Hormuz Red Zone", "Naval blockade", RiskLevel.HIGH, dispatcher, hormuz()));
    }

    private Voyage reload(int voyageId) {
        return voyages.findById(voyageId).orElseThrow();
    }

    @Test
    void aPlannedVoyageIsStoredWithItsRouteEventAndFuelCheck() {
        Voyage planned = service().planVoyage(mv1Vessel.getVesselId(), at("KWT-1"), port("MCT-1"), DEPARTURE);

        Voyage stored = reload(planned.getVoyageId());
        assertEquals(RouteStatus.ROUTED, stored.getRouteStatus());
        assertTrue(stored.getRoute().size() > 2, "around the coast and through the strait");
        assertEquals(portsByCode.get("KWT-1").getLocation(), stored.getRoute().get(0).getPoint());
        assertEquals(portsByCode.get("MCT-1").getLocation(), stored.getRoute().get(stored.getRoute().size() - 1).getPoint());
        for (int i = 0; i < stored.getRoute().size(); i++) {
            assertEquals(i, stored.getRoute().get(i).getSeq(), "waypoints keep their order");
        }
        assertEquals(planned.getDistanceNm(), stored.getDistanceNm(), 0.01);
        assertTrue(stored.getFuelSufficient());
        assertEquals(List.of(VoyageEventType.CREATED), stored.getHistory().stream().map(VoyageEvent::getEventType).toList());
        assertEquals("dina", stored.getHistory().get(0).getPerformedBy().getUsername());
        assertEquals(1, published.size());
    }

    @Test
    void aRedZoneOverHormuzGivesNoRouteAndAnOverrideIsAuditedInTheDatabase() {
        activateHormuzZone();
        VoyageService service = service();
        Voyage planned = service.planVoyage(mv1Vessel.getVesselId(), at("DOH-1"), port("MCT-1"), DEPARTURE);
        assertEquals(RouteStatus.NO_ROUTE, reload(planned.getVoyageId()).getRouteStatus());
        assertTrue(reload(planned.getVoyageId()).getRoute().isEmpty());
        assertTrue(planned.getRouteMessage().contains(RoutingService.CAUSE_BLOCKED), planned.getRouteMessage());

        service.overrideRoute(planned.getVoyageId(), "Naval escort arranged");

        Voyage stored = reload(planned.getVoyageId());
        assertEquals(RouteStatus.OVERRIDDEN, stored.getRouteStatus());
        assertEquals("Naval escort arranged", stored.getOverrideReason());
        assertFalse(stored.getRoute().isEmpty());
        assertEquals(List.of(VoyageEventType.CREATED, VoyageEventType.OVERRIDDEN),
                stored.getHistory().stream().map(VoyageEvent::getEventType).toList());
        List<AuditLog> audit = auditLog.findByEntity(AuditEntityType.VOYAGE, planned.getVoyageId());
        assertEquals(1, audit.size());
        assertEquals("OVERRIDE", audit.get(0).getAction());
        assertEquals("NO_ROUTE", audit.get(0).getOldValue());
        assertEquals("OVERRIDDEN", audit.get(0).getNewValue());
        assertEquals("dina", audit.get(0).getUser().getUsername());
    }

    @Test
    void theDivertListOnTheTaDataSkipsPortsBehindTheRedZone() {
        activateHormuzZone();
        VoyageService service = service();
        Voyage planned = service.planVoyage(mv1Vessel.getVesselId(), at("DOH-1"), port("MCT-1"), DEPARTURE);

        List<String> codes = service.divertOptions(planned.getVoyageId()).stream().map(o -> o.port().getCode()).toList();

        assertFalse(codes.contains("SOH-1"), "Sohar lies behind the strait");
        assertFalse(codes.contains("MCT-1"), "the destination itself");
        assertFalse(codes.contains("DOH-1"), "the origin itself");
        assertEquals(7, codes.size(), "the other Persian Gulf ports");

        service.divert(planned.getVoyageId(), port("AUH-1"), null);
        Voyage stored = reload(planned.getVoyageId());
        assertEquals(VoyageStatus.DIVERTED, stored.getStatus());
        assertEquals("AUH-1", stored.getDestination().getCode());
    }

    @Test
    void startingSavesTheVoyageAndTheVesselTogether() {
        VoyageService service = service();
        Voyage planned = service.planVoyage(mv1Vessel.getVesselId(), at("DOH-1"), port("AUH-1"), DEPARTURE);

        service.start(planned.getVoyageId());

        assertEquals(VoyageStatus.IN_TRANSIT, reload(planned.getVoyageId()).getStatus());
        assertEquals(VesselStatus.ON_VOYAGE, vessels.findById(mv1Vessel.getVesselId()).orElseThrow().getStatus());
    }

    @Test
    void ifSavingTheVoyageFailsTheVesselChangeIsRolledBack() {
        Voyage planned = service().planVoyage(mv1Vessel.getVesselId(), at("DOH-1"), port("AUH-1"), DEPARTURE);
        HibernateVoyageRepository failing = new HibernateVoyageRepository(db.sessionFactory()) {
            @Override
            public Voyage save(Voyage voyage) {
                throw new FleetOpsException("disk full");
            }
        };

        assertThrows(FleetOpsException.class, () -> service(failing).start(planned.getVoyageId()));

        assertEquals(VesselStatus.IDLE, vessels.findById(mv1Vessel.getVesselId()).orElseThrow().getStatus(), "NFR-07");
        assertEquals(VoyageStatus.PLANNED, reload(planned.getVoyageId()).getStatus());
    }

    @Test
    void activatingTheRedZoneRecalculatesAVoyageThroughTheStrait() {
        VoyageService service = service();
        Voyage planned = service.planVoyage(mv1Vessel.getVesselId(), at("KWT-1"), port("MCT-1"), DEPARTURE);
        activateHormuzZone();

        service.onEvent(new FleetEvent(FleetEventType.ZONE_CHANGED, areas.findActive().get(0)));

        Voyage stored = reload(planned.getVoyageId());
        assertEquals(RouteStatus.NO_ROUTE, stored.getRouteStatus());
        assertTrue(stored.getRoute().isEmpty());
        assertEquals(VoyageEventType.RECALCULATED, stored.getHistory().get(stored.getHistory().size() - 1).getEventType());
    }
}
