package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.VoyageEventType;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.VoyageEvent;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.DiversionOption.Kind;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;

/**
 * Shared set-up for the {@link DiversionAdvisor} tests, with the real routing and fuel services on the two
 * basins of {@link RoutingServiceTest}: west basin lng 0-4, corridor lat 1.8-2.2 lng 4-6, east basin lng 6-10,
 * all lat 0-4. The fuel settings are the defaults: 1 t per NM and a reserve of 100 t.
 */
abstract class DiversionAdvisorFixture {

    /** Tolerance for distances measured to an edge: the safe point lies 0.005 degrees beyond it. */
    static final double EDGE_NM = 0.5;

    /** A zone in the middle of the west basin. */
    static final RestrictedArea WEST_ZONE = RoutingServiceTest.zone("West zone", 1, 1, 3, 3);

    /** A zone in the middle of the east basin. */
    static final RestrictedArea EAST_ZONE = RoutingServiceTest.zone("East zone", 1, 7, 3, 9);

    /** Inside {@link #WEST_ZONE}, about 10 NM from its east edge. */
    static final GeoPoint TEN_NM_FROM_EDGE = p(2, 3 - 1 / 6.0);

    final List<RestrictedArea> zones = new ArrayList<>();
    final List<Port> ports = new ArrayList<>();
    Vessel vessel;
    RoutingService routing;
    FuelService fuel;
    DiversionAdvisor advisor;

    @BeforeEach
    void setUpAdvisor() {
        RestrictedAreaRepository areas = mock(RestrictedAreaRepository.class);
        PortRepository portRepository = mock(PortRepository.class);
        AuthService auth = mock(AuthService.class);
        SettingsRepository settings = mock(SettingsRepository.class);
        when(auth.currentUser()).thenReturn(RoutingServiceTest.DISPATCHER);
        when(portRepository.getNavigableArea()).thenReturn(RoutingServiceTest.WATER);
        when(portRepository.findAll()).thenAnswer(call -> List.copyOf(ports));
        when(areas.findActive()).thenAnswer(call -> List.copyOf(zones));
        routing = new RoutingService(areas, portRepository, new PositionCheck(settings), auth);
        fuel = new FuelService(settings, auth);
        advisor = new DiversionAdvisor(routing, portRepository, fuel);
        vessel = new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, p(2, 2));
        vessel.setVesselId(1);
        vessel.setFuelBurnPerNm(null);
    }

    static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    Port port(int id, String name, GeoPoint at) {
        Port port = new Port("P-" + id, name, null, at);
        port.setPortId(id);
        ports.add(port);
        return port;
    }

    /** A voyage that has started: it starts at the vessel's position. */
    Voyage underway(GeoPoint at, Port destination) {
        vessel.setPosition(at);
        Voyage voyage = new Voyage(vessel, null, destination, RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));
        voyage.setVoyageId(1);
        voyage.getHistory().add(new VoyageEvent(voyage, RoutingServiceTest.DISPATCHER, VoyageEventType.STARTED, null));
        return voyage;
    }

    static DiversionOption option(DiversionRecommendation recommendation, String portName) {
        return recommendation.options().stream()
                .filter(o -> o.kind() == Kind.PORT && o.port().getName().equals(portName))
                .findFirst().orElse(null);
    }

    static List<Kind> kinds(DiversionRecommendation recommendation) {
        return recommendation.options().stream().map(DiversionOption::kind).toList();
    }

    static List<String> labels(DiversionRecommendation recommendation) {
        return recommendation.options().stream().map(o -> o.kind() == Kind.PORT ? o.port().getName() : o.kind().name()).toList();
    }

    /** No leg of the option's route touches an active zone. */
    void assertNeverEntersAZone(DiversionOption option) {
        assertEquals(0.0, option.insideZonesNm(), option.port().getName());
        List<GeoPoint> points = option.route().getPoints();
        for (int i = 1; i < points.size(); i++) {
            for (RestrictedArea zone : zones) {
                assertFalse(zone.intersects(points.get(i - 1), points.get(i)),
                        "the route to " + option.port().getName() + " touches " + zone.getName());
            }
        }
    }
}
