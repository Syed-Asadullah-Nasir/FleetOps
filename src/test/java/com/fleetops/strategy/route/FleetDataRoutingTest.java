package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.assertSafeRoute;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.service.fleet.FleetFile;
import com.fleetops.service.fleet.FleetFileReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Routing on the TA's data ({@code data/fleet_adjusted.json}: 10 ports, 15 vessels, the Persian Gulf and
 * the Gulf of Oman joined by the Strait of Hormuz).
 */
@Tag("unit")
class FleetDataRoutingTest {

    /** NFR-01: one route calculation must finish within 3 seconds. */
    private static final long LIMIT_MILLIS = 3000;

    /** Ports east of the strait; all others lie in the Persian Gulf. */
    private static final Set<String> GULF_OF_OMAN = Set.of("SOH-1", "MCT-1");

    /** A red zone over the narrowest part of the Strait of Hormuz, reaching the land on both sides. */
    private static final RestrictedArea HORMUZ = new RestrictedArea("Hormuz Red Zone", "Naval blockade", RiskLevel.HIGH,
            RouteFixtures.ADMIN, List.of(new GeoPoint(26.2, 56.3), new GeoPoint(26.8, 56.3),
                    new GeoPoint(26.8, 56.6), new GeoPoint(26.2, 56.6)));

    private static NavigableArea water;
    private static Map<String, GeoPoint> ports;
    private static List<GeoPoint> vessels;

    private final VisibilityGraphRouteStrategy strategy = new VisibilityGraphRouteStrategy();

    @BeforeAll
    static void readFleetFile() {
        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        water = new NavigableArea("Gulf", file.water());
        ports = file.ports().stream().collect(Collectors.toMap(FleetFile.PortRecord::code, FleetFile.PortRecord::position));
        vessels = file.vessels().stream().map(FleetFile.VesselRecord::position).toList();
        assertEquals(10, ports.size());
        assertEquals(15, vessels.size());
    }

    private RouteResult timed(Function<Void, RouteResult> calculation, String what) {
        long start = System.nanoTime();
        try {
            return calculation.apply(null);
        } finally {
            long millis = (System.nanoTime() - start) / 1_000_000;
            assertTrue(millis < LIMIT_MILLIS, what + " took " + millis + " ms (NFR-01 allows " + LIMIT_MILLIS + ")");
        }
    }

    @Test
    void everyVesselReachesEveryPortWithinThreeSecondsEach() {
        for (GeoPoint vessel : vessels) {
            for (Map.Entry<String, GeoPoint> port : ports.entrySet()) {
                RouteResult route = timed(x -> strategy.findRoute(vessel, port.getValue(), water, List.of()),
                        "route " + vessel + " -> " + port.getKey());
                assertSafeRoute(route, vessel, port.getValue(), water, List.of());
            }
        }
    }

    @Test
    void kuwaitToMuscatPassesTheStraitAndIsLongerThanTheStraightLine() {
        GeoPoint kuwait = ports.get("KWT-1");
        GeoPoint muscat = ports.get("MCT-1");

        RouteResult route = strategy.findRoute(kuwait, muscat, water, List.of());

        assertSafeRoute(route, kuwait, muscat, water, List.of());
        assertTrue(route.getPoints().size() > 2, "bends around the coast");
        assertTrue(route.getDistanceNm() > kuwait.distanceNmTo(muscat));
        assertTrue(route.getDistanceNm() < 2 * kuwait.distanceNmTo(muscat), "no wild detour: " + route.getDistanceNm());
    }

    @Test
    void aRedZoneOverTheStraitMeansNoRouteBetweenTheTwoGulfsButRoutesWithinEach() {
        List<RestrictedArea> zones = List.of(HORMUZ);
        for (Map.Entry<String, GeoPoint> from : ports.entrySet()) {
            for (Map.Entry<String, GeoPoint> to : ports.entrySet()) {
                boolean sameSide = GULF_OF_OMAN.contains(from.getKey()) == GULF_OF_OMAN.contains(to.getKey());
                String what = "route " + from.getKey() + " -> " + to.getKey();
                if (sameSide) {
                    RouteResult route = timed(x -> strategy.findRoute(from.getValue(), to.getValue(), water, zones), what);
                    assertSafeRoute(route, from.getValue(), to.getValue(), water, zones);
                } else {
                    timed(x -> {
                        assertThrows(NoRouteAvailableException.class,
                                () -> strategy.findRoute(from.getValue(), to.getValue(), water, zones), what);
                        return null;
                    }, what);
                }
            }
        }
    }

    @Test
    void aVesselInsideTheRedZoneLeavesTowardsTheGulfAndCanReachDohaButNotMuscat() {
        GeoPoint inStrait = new GeoPoint(26.43, 56.43);
        ExitRouteStrategy exit = new ExitRouteStrategy();
        List<RestrictedArea> zones = List.of(HORMUZ);

        RouteResult toDoha = timed(x -> exit.findRoute(inStrait, ports.get("DOH-1"), water, zones), "exit route to Doha");

        assertSafeRoute(toDoha, inStrait, ports.get("DOH-1"), water, zones);
        assertTrue(toDoha.getWaypoints().get(1).isExitLeg());
        assertTrue(!HORMUZ.contains(toDoha.getPoints().get(1)));
        assertThrows(NoRouteAvailableException.class, () -> exit.findRoute(inStrait, ports.get("MCT-1"), water, zones));
    }
}
