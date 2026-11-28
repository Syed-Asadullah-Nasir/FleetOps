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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The diversion options on the TA's data, with a red zone over the Strait of Hormuz. */
@Tag("unit")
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
        result.options().stream().filter(o -> o.kind() != DiversionOption.Kind.PROCEED_THROUGH)
                .forEach(o -> assertEquals(0.0, o.insideZonesNm(), o.reason()));
        DiversionOption through = result.options().stream().filter(o -> o.kind() == DiversionOption.Kind.PROCEED_THROUGH)
                .findFirst().orElseThrow();
        assertEquals(DiversionCategory.NEEDS_OVERRIDE, through.category(), "the only way to Muscat crosses the zone");
        assertTrue(millis < LIMIT_MILLIS, "the options took " + millis + " ms (NFR-01 allows " + LIMIT_MILLIS + ")");
    }

    /** The Hormuz Red Zone as drawn on the local system, with MV-4 Dragon inside it at 26.4 N, 56.0 E. */
    private static final RestrictedArea REAL_HORMUZ = new RestrictedArea("Hormuz Red Zone", "Naval blockade", RiskLevel.HIGH,
            RoutingServiceTest.DISPATCHER, List.of(new GeoPoint(26.506223, 55.231253), new GeoPoint(25.783451, 55.875404),
                    new GeoPoint(26.268741, 57.048679), new GeoPoint(26.991513, 56.174475)));

    @Test
    void dragonInsideTheHormuzZoneIsSentToShelterAtBandarAbbas() {
        DiversionAdvisor advisor = advisor(List.of(REAL_HORMUZ));
        Vessel vessel = new Vessel("MV-4", "Dragon", "bulk grain", 9000, 5800, 0.5, 13, new GeoPoint(26.4, 56.0));
        vessel.setFuelBurnPerNm(null);
        Voyage voyage = new Voyage(vessel, null, port("AUH-1"), RoutingServiceTest.DISPATCHER, LocalDateTime.of(2026, 12, 1, 6, 0));

        advisor.advise(voyage); // the route planner has already warmed the routing code when this screen opens
        long start = System.nanoTime();
        DiversionRecommendation result = advisor.advise(voyage);
        long millis = (System.nanoTime() - start) / 1_000_000;

        DiversionOption recommended = result.recommended().orElseThrow();
        assertEquals(DiversionOption.Kind.PORT, recommended.kind(), result.message());
        assertEquals("Bandar Abbas", recommended.port().getName());
        assertEquals(14.4, recommended.totalNm(), 0.2, "Bandar Abbas is 14.4 NM away");
        assertEquals(DiversionCategory.RECOMMENDED, recommended.category());
        assertTrue(recommended.overrideRequired(), "the port lies inside the zone: a written reason");
        assertTrue(result.options().stream().noneMatch(o -> o.kind() == DiversionOption.Kind.HOLD_HERE),
                "no Hold position inside a zone at sea");
        DiversionOption exit = result.options().stream().filter(o -> o.kind() == DiversionOption.Kind.EXIT_AND_HOLD)
                .findFirst().orElseThrow();
        assertEquals(28.6, exit.totalNm(), 0.5, "the hold point lies just outside the zone, not 30 NM beyond it");
        assertEquals(28.4, exit.insideZonesNm(), 0.5);
        assertTrue(result.options().stream().anyMatch(o -> o.kind() == DiversionOption.Kind.PROCEED_THROUGH));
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
