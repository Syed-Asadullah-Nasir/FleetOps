package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.FleetFile;
import com.fleetops.service.fleet.FleetFileReader;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The diversion options on the TA's data, with a red zone over the Strait of Hormuz. */
class DiversionAdvisorFleetDataTest {

    /** NFR-01: the options for one voyage within 3 seconds. */
    private static final long LIMIT_MILLIS = 3000;

    private static final RestrictedArea HORMUZ = new RestrictedArea("Hormuz Red Zone", "Naval blockade", RiskLevel.HIGH,
            RoutingServiceTest.DISPATCHER, List.of(new GeoPoint(26.2, 56.3), new GeoPoint(26.8, 56.3),
                    new GeoPoint(26.8, 56.6), new GeoPoint(26.2, 56.6)));

    private static NavigableArea water;
    private static final List<Port> PORTS = new ArrayList<>();
    private static FleetFile.VesselRecord cygnus;

    @BeforeAll
    static void readFleetFile() {
        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        water = new NavigableArea("Gulf", file.water());
        int id = 1;
        for (FleetFile.PortRecord record : file.ports()) {
            Port port = new Port(record.code(), record.name(), null, record.position());
            port.setPortId(id++);
            PORTS.add(port);
        }
        cygnus = file.vessels().stream().filter(v -> v.code().equals("MV-3")).findFirst().orElseThrow();
    }

    @Test
    void cygnusBoundForMuscatBehindTheBlockedStraitIsSentToDoha() {
        DiversionAdvisor advisor = advisor(List.of(HORMUZ));
        Vessel vessel = new Vessel(cygnus.code(), cygnus.name(), cygnus.cargoType(), 9000, cygnus.fuelT(), 0.5,
                cygnus.speedKnots(), cygnus.position());
        vessel.setFuelBurnPerNm(null);
        Voyage voyage = new Voyage(vessel, null, port("MCT-1"), RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        long start = System.nanoTime();
        DiversionRecommendation result = advisor.advise(voyage);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(Situation.OUTSIDE_BLOCKED, result.situation());
        DiversionOption recommended = result.recommended().orElseThrow();
        assertEquals("Doha", recommended.port().getName(), result.message());
        assertTrue(result.message().contains("Recommended: Doha"), result.message());
        assertNull(DiversionAdvisorFixture.option(result, "Sohar"), "Sohar lies behind the blocked strait");
        assertNull(DiversionAdvisorFixture.option(result, "Muscat"), "the current destination is not offered");
        assertTrue(result.options().stream().anyMatch(o -> o.reason().contains("nearest to Muscat")));
        result.options().forEach(o -> assertEquals(0.0, o.insideZonesNm(), o.reason()));
        assertTrue(millis < LIMIT_MILLIS, "the options took " + millis + " ms (NFR-01 allows " + LIMIT_MILLIS + ")");
    }

    private static Port port(String code) {
        return PORTS.stream().filter(p -> p.getCode().equals(code)).findFirst().orElseThrow();
    }

    private static DiversionAdvisor advisor(List<RestrictedArea> zones) {
        RestrictedAreaRepository areas = mock(RestrictedAreaRepository.class);
        PortRepository ports = mock(PortRepository.class);
        AuthService auth = mock(AuthService.class);
        SettingsRepository settings = mock(SettingsRepository.class);
        when(auth.currentUser()).thenReturn(RoutingServiceTest.DISPATCHER);
        when(ports.getNavigableArea()).thenReturn(water);
        when(ports.findAll()).thenReturn(List.copyOf(PORTS));
        when(areas.findActive()).thenReturn(zones);
        RoutingService routing = new RoutingService(areas, ports, new PositionCheck(settings), auth);
        return new DiversionAdvisor(routing, ports, new FuelService(settings, auth));
    }
}
