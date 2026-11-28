package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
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
import com.fleetops.testsupport.MutableClock;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The simulated clock on the real schema (H2) with real Hibernate transactions and the TA's adjusted fleet
 * data. All services share one publisher, as the application wires them, and {@code tick()} is called
 * directly with a hand-moved clock, so no real time passes.
 */
@Tag("integration")
class SimulationIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private final MutableClock clock = new MutableClock(LocalDateTime.of(2026, 12, 1, 6, 0));
    private final List<FleetEvent> events = new ArrayList<>();
    private final Map<String, Port> ports = new HashMap<>();
    private final List<Vessel> fleet = new ArrayList<>();
    /** Id of a vessel whose row is changed behind the clock's back just before the clock saves it; 0 for none. */
    private final AtomicInteger interfereWith = new AtomicInteger();
    private HibernateVoyageRepository voyageRepository;
    private HibernateVesselRepository vesselRepository;
    private HibernateAlertRepository alertRepository;
    private HibernateRestrictedAreaRepository areas;
    private User dispatcher;
    private AuthService auth;
    private VoyageService voyages;
    private SimulationService simulation;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        events.clear();
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(dispatcher);

        HibernatePortRepository portRepository = new HibernatePortRepository(db.sessionFactory());
        voyageRepository = new HibernateVoyageRepository(db.sessionFactory());
        alertRepository = new HibernateAlertRepository(db.sessionFactory());
        areas = new HibernateRestrictedAreaRepository(db.sessionFactory());
        vesselRepository = new HibernateVesselRepository(db.sessionFactory()) {
            @Override
            public Vessel save(Vessel vessel) {
                if (vessel.getVesselId() == interfereWith.get()) {
                    bumpVersionInAnotherConnection(vessel.getVesselId());
                }
                return super.save(vessel);
            }
        };
        JdbcSettingsRepository settings = new JdbcSettingsRepository(db.databaseManager());

        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        portRepository.saveNavigableArea(new NavigableArea("Gulf", file.water()));
        for (FleetFile.PortRecord record : file.ports()) {
            ports.put(record.code(), portRepository.save(new Port(record.code(), record.name(), null, record.position())));
        }
        for (FleetFile.VesselRecord record : file.vessels()) {
            Vessel vessel = new Vessel(record.code(), record.name(), record.cargoType(), 10_000, record.fuelT(), 0.5,
                    record.speedKnots(), record.position());
            vessel.setFuelBurnPerNm(null);
            fleet.add(vesselRepository.save(vessel));
        }

        HibernateUnitOfWork work = new HibernateUnitOfWork(db.sessionFactory());
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(events::add);
        AuditService audit = new AuditService(new HibernateAuditLogRepository(db.sessionFactory()), auth);
        PositionCheck positions = new PositionCheck(settings);
        RoutingService routing = new RoutingService(areas, portRepository, positions, auth);
        FuelService fuel = new FuelService(settings, auth);
        AlertService alerts = new AlertService(alertRepository, settings, new HibernateAssistanceRequestRepository(db.sessionFactory()),
                audit, work, publisher, auth);
        voyages = new VoyageService(voyageRepository, vesselRepository, portRepository, routing, fuel, audit, positions, work,
                publisher, auth, clock);
        ConflictDetectionService conflicts = new ConflictDetectionService(alerts, areas, voyageRepository, vesselRepository, routing,
                new DiversionAdvisor(routing, portRepository, fuel));
        publisher.subscribe(voyages);
        publisher.subscribe(conflicts);
        simulation = new SimulationService(voyageRepository, vesselRepository, voyages, fuel, alerts, work, publisher, auth, clock);
    }

    /** Changes the vessel's row in its own committed transaction, as another user's save would. */
    private void bumpVersionInAnotherConnection(int vesselId) {
        try (Connection connection = db.databaseManager().getDataSource().getConnection();
                PreparedStatement update = connection.prepareStatement("UPDATE vessels SET version = version + 1 WHERE vessel_id = ?")) {
            update.setInt(1, vesselId);
            update.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private Vessel vessel(int index) {
        return fleet.get(index);
    }

    private Vessel stored(Vessel vessel) {
        return vesselRepository.findById(vessel.getVesselId()).orElseThrow();
    }

    private Voyage stored(Voyage voyage) {
        return voyageRepository.findById(voyage.getVoyageId()).orElseThrow();
    }

    /** Plans a voyage from the vessel's position to a port and starts it. */
    private Voyage sail(Vessel vessel, String portCode) {
        Voyage voyage = voyages.planVoyage(vessel.getVesselId(), 0, ports.get(portCode).getPortId(), clock.localNow());
        voyages.start(voyage.getVoyageId());
        return voyage;
    }

    private long moves(Vessel vessel) {
        return events.stream()
                .filter(e -> e.getType() == FleetEventType.VESSEL_MOVED && ((Vessel) e.getPayload()).getVesselId() == vessel.getVesselId())
                .count();
    }

    // --- FR-57, FR-59 --------------------------------------------------------------------------------

    @Test
    void aVesselSailsToMuscatTickByTickUntilTheVoyageIsCompleted() {
        Vessel mv1 = vessel(0);
        Voyage voyage = sail(mv1, "MCT-1");
        double distance = stored(voyage).getDistanceNm();
        double fuelBefore = stored(mv1).getFuelCurrentT();
        simulation.setSpeed(SimulationService.MAX_SPEED);
        events.clear();

        int beats = 0;
        while (stored(voyage).getStatus() != VoyageStatus.COMPLETED && beats < 1000) {
            clock.advance(java.time.Duration.ofSeconds(1));
            simulation.tick();
            beats++;
        }

        Voyage done = stored(voyage);
        Vessel arrived = stored(mv1);
        assertEquals(VoyageStatus.COMPLETED, done.getStatus(), "after " + beats + " beats");
        assertEquals(VesselStatus.IDLE, arrived.getStatus());
        GeoPoint muscat = ports.get("MCT-1").getLocation();
        assertEquals(0.0, arrived.getPosition().distanceNmTo(muscat), 0.01);
        assertEquals(fuelBefore - distance, arrived.getFuelCurrentT(), 0.05 * distance + 1, "about 1 t per NM sailed");
        assertEquals(beats, moves(mv1), "one VESSEL_MOVED per beat");
        assertTrue(events.stream().anyMatch(e -> e.getType() == FleetEventType.VOYAGE_CHANGED), "the completion was announced");
        assertEquals(clock.localNow(), arrived.getPositionUpdatedAt().withNano(0));
    }

    // --- FR-78 ---------------------------------------------------------------------------------------

    @Test
    void aVesselWithLittleFuelStopsHeldWithAStoredCriticalAlert() {
        Vessel mv1 = vessel(0);
        mv1.setFuelCurrentT(5);
        mv1 = vesselRepository.save(mv1);
        fleet.set(0, mv1);
        Voyage voyage = sail(mv1, "MCT-1");
        simulation.setSpeed(SimulationService.MAX_SPEED);

        for (int i = 0; i < 20; i++) {
            simulation.tick();
        }

        assertEquals(VoyageStatus.HELD, stored(voyage).getStatus());
        Vessel empty = stored(mv1);
        assertEquals(VesselStatus.HELD, empty.getStatus());
        assertEquals(0.0, empty.getFuelCurrentT());
        List<Alert> lowFuel = alertRepository.findByVessel(mv1.getVesselId()).stream()
                .filter(a -> a.getType() == AlertType.LOW_FUEL).toList();
        Alert critical = lowFuel.stream().filter(a -> a.getSeverity() == AlertSeverity.CRITICAL).findFirst().orElseThrow();
        assertTrue(critical.getMessage().startsWith(ConflictDetectionService.OUT_OF_FUEL_PREFIX), critical.getMessage());
        assertEquals(AlertStatus.OPEN, critical.getStatus(), "kept open while the tank is empty");
        assertEquals(1, lowFuel.stream().filter(a -> a.getSeverity() == AlertSeverity.CRITICAL).count());
        GeoPoint stoppedAt = empty.getPosition();
        simulation.tick();
        assertEquals(stoppedAt, stored(mv1).getPosition(), "a held vessel stays where it stopped (FR-70)");
    }

    // --- FR-67 ---------------------------------------------------------------------------------------

    @Test
    void sailingIntoARestrictedAreaRaisesTheVesselInsideAlert() {
        Vessel mv1 = vessel(0);
        Voyage voyage = sail(mv1, "MCT-1");
        GeoPoint ahead = stored(voyage).getRoute().get(1).getPoint();
        // Stored directly, so no ZONE_CHANGED makes the voyage go around it: the vessel sails straight in.
        areas.save(new RestrictedArea("Sudden zone", null, RiskLevel.HIGH, dispatcher, List.of(
                new GeoPoint(ahead.getLat() - 0.3, ahead.getLng() - 0.3), new GeoPoint(ahead.getLat() + 0.3, ahead.getLng() - 0.3),
                new GeoPoint(ahead.getLat() + 0.3, ahead.getLng() + 0.3), new GeoPoint(ahead.getLat() - 0.3, ahead.getLng() + 0.3))));
        simulation.setSpeed(SimulationService.MAX_SPEED);

        for (int i = 0; i < 300 && alertRepository.findByVessel(mv1.getVesselId()).stream()
                .noneMatch(a -> a.getType() == AlertType.VESSEL_IN_RESTRICTED_AREA); i++) {
            simulation.tick();
        }

        Alert inside = alertRepository.findByVessel(mv1.getVesselId()).stream()
                .filter(a -> a.getType() == AlertType.VESSEL_IN_RESTRICTED_AREA).findFirst().orElseThrow();
        assertEquals(AlertSeverity.CRITICAL, inside.getSeverity());
        assertEquals("Sudden zone", inside.getRestrictedArea().getName());
    }

    // --- FR-83: one transaction per vessel -----------------------------------------------------------

    @Test
    void aRealVersionConflictSkipsOnlyThatVesselAndItMovesOnTheNextBeat() {
        Vessel first = vessel(0);
        Vessel second = vessel(1);
        sail(first, "MCT-1");
        sail(second, "DOH-1");
        GeoPoint secondBefore = stored(second).getPosition();
        GeoPoint firstBefore = stored(first).getPosition();
        interfereWith.set(second.getVesselId());
        events.clear();

        simulation.tick();

        assertNotEquals(firstBefore, stored(first).getPosition(), "the first vessel moved");
        assertEquals(secondBefore, stored(second).getPosition(), "the second vessel's move was rolled back");
        assertEquals(1, moves(first));
        assertEquals(0, moves(second), "no event for a move that was not saved");

        interfereWith.set(0);
        simulation.tick();

        assertNotEquals(secondBefore, stored(second).getPosition(), "the next beat moves it");
    }

    @Test
    void aConflictInTheBeatWhereAVesselRunsOutOfFuelRollsBackAllOfThatVesselsChangesButNotTheOthers() {
        Vessel empty = vessel(0);
        empty.setFuelCurrentT(0.5);
        empty = vesselRepository.save(empty);
        fleet.set(0, empty);
        Vessel other = vessel(1);
        Voyage runsOut = sail(empty, "MCT-1");
        sail(other, "DOH-1");
        simulation.setSpeed(SimulationService.MAX_SPEED);
        GeoPoint otherBefore = stored(other).getPosition();
        int eventsBefore = stored(runsOut).getHistory().size();
        long criticalBefore = alertRepository.findByVessel(empty.getVesselId()).stream()
                .filter(a -> a.getSeverity() == AlertSeverity.CRITICAL).count();
        interfereWith.set(empty.getVesselId());

        simulation.tick();

        Voyage untouched = stored(runsOut);
        assertEquals(VoyageStatus.IN_TRANSIT, untouched.getStatus(), "the hold was rolled back with the move");
        assertEquals(eventsBefore, untouched.getHistory().size(), "no history entry of the rolled-back step");
        assertEquals(0.5, stored(empty).getFuelCurrentT(), "no fuel was burned in the rolled-back step");
        assertEquals(criticalBefore, alertRepository.findByVessel(empty.getVesselId()).stream()
                .filter(a -> a.getSeverity() == AlertSeverity.CRITICAL).count(), "no out-of-fuel alert was stored");
        assertNotEquals(otherBefore, stored(other).getPosition(), "the other vessel's own transaction committed");

        interfereWith.set(0);
        simulation.tick();

        assertEquals(VoyageStatus.HELD, stored(runsOut).getStatus(), "the next beat does the whole step (FR-78)");
        assertEquals(criticalBefore + 1, alertRepository.findByVessel(empty.getVesselId()).stream()
                .filter(a -> a.getSeverity() == AlertSeverity.CRITICAL).count());
    }

    // --- FR-87 ---------------------------------------------------------------------------------------

    @Test
    void aNewClockStartsPausedAndContinuesFromTheStoredState() {
        Vessel mv1 = vessel(0);
        sail(mv1, "MCT-1");
        simulation.tick();
        simulation.tick();
        GeoPoint afterTwoBeats = stored(mv1).getPosition();

        SimulationService afterRestart = new SimulationService(voyageRepository, vesselRepository, voyages,
                new FuelService(new JdbcSettingsRepository(db.databaseManager()), auth),
                mock(AlertService.class), new HibernateUnitOfWork(db.sessionFactory()), new FleetEventPublisher(), auth, clock);
        assertFalse(afterRestart.isRunning());
        afterRestart.tick();

        GeoPoint afterThird = stored(mv1).getPosition();
        assertNotEquals(afterTwoBeats, afterThird);
        assertTrue(afterThird.distanceNmTo(afterTwoBeats) < afterThird.distanceNmTo(mv1.getPosition()),
                "it went on from where the old clock left it");
    }

    // --- NFR-02 --------------------------------------------------------------------------------------

    @Test
    void aBeatWithTheWholeFleetUnderWayTakesLessThanOneSecond() {
        String[] targets = {"MCT-1", "DOH-1", "KWT-1"};
        int underWay = 0;
        for (int i = 0; i < fleet.size(); i++) {
            for (String target : targets) {
                try {
                    sail(vessel(i), target);
                    underWay++;
                    break;
                } catch (RuntimeException sameOrNoRoute) {
                    // try the next port
                }
            }
        }
        assertEquals(fleet.size(), underWay, "all fifteen vessels are under way");
        simulation.tick();   // warm-up

        long start = System.nanoTime();
        simulation.tick();
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(millis < 1000, "one beat for " + fleet.size() + " vessels took " + millis + " ms (NFR-02 allows 1 s)");
    }
}
