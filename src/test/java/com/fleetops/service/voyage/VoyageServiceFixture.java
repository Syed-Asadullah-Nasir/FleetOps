package com.fleetops.service.voyage;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.service.admin.AuditService;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.testsupport.MutableClock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;

/**
 * Shared set-up for the VoyageService tests: in-memory repositories, the real RoutingService on the
 * two-basin map of {@link RoutingServiceTest}, the real FuelService with the default settings
 * (1 t/NM, 100 t reserve) and the real PositionCheck (0.5 NM tolerance).
 */
abstract class VoyageServiceFixture {

    static final User DISPATCHER = RoutingServiceTest.DISPATCHER;
    static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    static final User OPERATOR = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);
    static final LocalDateTime DEPARTURE = LocalDateTime.of(2026, 12, 1, 8, 0);

    /** Ports: 1 West Harbour (2, 1), 2 East Harbour (2, 9), 3 North East (3.5, 9.5), 4 South West (0.5, 0.5). */
    Port west;
    Port east;
    Port northEast;
    Port southWest;
    Vessel vessel;

    VoyageRepository voyages;
    VesselRepository vessels;
    PortRepository ports;
    RestrictedAreaRepository areas;
    AuditService audit;
    /** Commits and rolls back like the real unit of work, without a database. */
    FakeUnitOfWork work;
    AuthService auth;
    FuelService fuel;
    FleetEventPublisher publisher;
    final List<FleetEvent> published = new ArrayList<>();
    final List<RestrictedArea> activeZones = new ArrayList<>();
    final Map<Integer, Voyage> storedVoyages = new LinkedHashMap<>();
    final Map<Integer, Port> storedPorts = new LinkedHashMap<>();
    RoutingService routing;
    VoyageService service;
    final MutableClock clock = new MutableClock(LocalDateTime.of(2026, 12, 1, 6, 0));

    @BeforeEach
    void setUpFixture() {
        west = port(1, "WEST", "West Harbour", RoutingServiceTest.p(2, 1));
        east = port(2, "EAST", "East Harbour", RoutingServiceTest.p(2, 9));
        northEast = port(3, "NE", "North East", RoutingServiceTest.p(3.5, 9.5));
        southWest = port(4, "SW", "South West", RoutingServiceTest.p(0.5, 0.5));
        vessel = new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, RoutingServiceTest.p(2, 2));
        vessel.setVesselId(1);
        vessel.setFuelBurnPerNm(null);

        voyages = mock(VoyageRepository.class);
        vessels = mock(VesselRepository.class);
        ports = mock(PortRepository.class);
        areas = mock(RestrictedAreaRepository.class);
        audit = mock(AuditService.class);
        work = new FakeUnitOfWork();
        auth = mock(AuthService.class);
        SettingsRepository settings = mock(SettingsRepository.class);

        when(auth.currentUser()).thenReturn(DISPATCHER);
        OPERATOR.setUserId(30);
        when(vessels.findByOperator(OPERATOR.getUserId())).thenAnswer(call -> vessel);
        when(ports.getNavigableArea()).thenReturn(RoutingServiceTest.WATER);
        when(ports.findById(any())).thenAnswer(call -> Optional.ofNullable(storedPorts.get(call.<Integer>getArgument(0))));
        when(ports.findAll()).thenAnswer(call -> List.copyOf(storedPorts.values()));
        when(areas.findActive()).thenAnswer(call -> List.copyOf(activeZones));
        when(vessels.findById(any())).thenAnswer(call ->
                call.<Integer>getArgument(0) == vessel.getVesselId() ? Optional.of(vessel) : Optional.empty());
        when(vessels.save(any(Vessel.class))).thenAnswer(call -> call.getArgument(0));
        when(voyages.findById(any())).thenAnswer(call -> Optional.ofNullable(storedVoyages.get(call.<Integer>getArgument(0))));
        when(voyages.findByVessel(anyInt())).thenAnswer(call -> storedVoyages.values().stream()
                .filter(v -> v.getVessel().getVesselId() == call.<Integer>getArgument(0)).toList());
        when(voyages.findActive()).thenAnswer(call -> storedVoyages.values().stream()
                .filter(v -> v.getStatus() != VoyageStatus.COMPLETED && v.getStatus() != VoyageStatus.CANCELLED).toList());
        when(voyages.save(any(Voyage.class))).thenAnswer(call -> {
            Voyage v = call.getArgument(0);
            if (v.getVoyageId() == 0) {
                v.setVoyageId(storedVoyages.size() + 1);
            }
            storedVoyages.put(v.getVoyageId(), v);
            return v;
        });

        PositionCheck positions = new PositionCheck(settings);
        routing = new RoutingService(areas, ports, positions, auth);
        fuel = new FuelService(settings, auth);
        publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        service = new VoyageService(voyages, vessels, ports, routing, fuel, audit, positions, work, publisher, auth, clock);
    }

    private Port port(int id, String code, String name, GeoPoint at) {
        Port port = new Port(code, name, null, at);
        port.setPortId(id);
        storedPorts.put(id, port);
        return port;
    }

    /**
     * Plans West Harbour to East Harbour, the normal case. A voyage can only start from the port the vessel is at
     * (origin rule, approved extension), so the vessel is at West Harbour while the voyage is planned; afterwards it
     * is back at its fixture position, as if it had left the harbour (the voyage keeps its origin).
     */
    Voyage planWestToEast() {
        return planFrom(west, east);
    }

    /** Plans a voyage from a port with the vessel at that port, then puts the vessel back where it was. */
    Voyage planFrom(Port origin, Port destination) {
        GeoPoint before = vessel.getPosition();
        vessel.setPosition(origin.getLocation());
        try {
            return service.planVoyage(vessel.getVesselId(), origin.getPortId(), destination.getPortId(), DEPARTURE);
        } finally {
            vessel.setPosition(before);
        }
    }

    /** Blocks the corridor between the basins. */
    void blockStrait() {
        activeZones.add(RoutingServiceTest.strait());
    }

    Voyage stored(int voyageId) {
        return storedVoyages.get(voyageId);
    }
}
