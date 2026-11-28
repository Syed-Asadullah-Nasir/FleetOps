package com.fleetops.integration;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.AppContext;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.observer.FleetEventType;
import com.fleetops.service.sync.ChangePoller;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The time limits the SRS names, measured on the real application and the H2 database ({@link FleetWorld}).
 * These are the only integration tests that need real time; every wait is bounded, so a slow machine makes them
 * fail with the measured times instead of hanging.
 *
 * <ul>
 *   <li>NFR-01: a route calculation for one voyage finishes within 3 seconds on the TA's data. Measured through
 *       {@code VoyageService.planVoyage}, so the time includes reading the data and saving the voyage.</li>
 *   <li>NFR-02: a change made in another window is visible within about 1 second. The windows are separate
 *       programs that only share the database, so a change reaches the other window through the
 *       {@link ChangePoller}, which reads the database every {@value ChangePoller#INTERVAL_MS} ms. The bound checked
 *       is one polling interval plus 500 ms for reading the database and delivering the event.</li>
 * </ul>
 */
@Tag("integration")
class TimingIntegrationTest {

    /** NFR-01. */
    private static final long ROUTE_LIMIT_MS = 3_000;

    /** NFR-02: one polling cycle plus the time to read the change and deliver it. */
    private static final long POLL_LIMIT_MS = ChangePoller.INTERVAL_MS + 500;

    private FleetWorld world;

    @BeforeEach
    void setUp() throws Exception {
        world = FleetWorld.create();
    }

    @AfterEach
    void tearDown() {
        world.close();
    }

    @Test
    void everyVesselsVoyageIsPlannedWithItsRouteWithinThreeSecondsAlsoWithTheStraitBlocked() {
        world.createHormuzZone();
        AppContext dina = world.open("dina");
        List<String> slow = new ArrayList<>();
        long slowest = 0;
        for (int i = 1; i <= 15; i++) {
            Vessel vessel = world.vessel("MV-" + i);
            for (String port : List.of("MCT-1", "KWT-1")) {
                long start = System.nanoTime();
                Voyage voyage = dina.voyages().planVoyage(vessel.getVesselId(), 0, world.port(port).getPortId(),
                        FleetWorld.START);
                long ms = (System.nanoTime() - start) / 1_000_000;
                slowest = Math.max(slowest, ms);
                if (ms > ROUTE_LIMIT_MS) {
                    slow.add(vessel.getCode() + " to " + port + ": " + ms + " ms");
                }
                dina.voyages().cancel(voyage.getVoyageId());
            }
        }
        assertTrue(slow.isEmpty(), "over " + ROUTE_LIMIT_MS + " ms: " + slow + " (slowest " + slowest + " ms)");
    }

    @Test
    void aChangeMadeInAnotherWindowReachesThisWindowsListenersWithinOnePollingCycle() throws Exception {
        AppContext viewer = world.open("dina");
        AppContext dave = world.open("dave");
        AppContext olga = world.open("olga");
        Map<FleetEventType, Long> firstSeen = new ConcurrentHashMap<>();
        viewer.events().subscribe(event -> {
            if (event.isExternal()) {
                firstSeen.putIfAbsent(event.getType(), System.nanoTime());
            }
        });
        viewer.startChangePolling();
        // the first reading is only the baseline; give it one whole cycle before changing anything
        Thread.sleep(ChangePoller.INTERVAL_MS + 300);
        firstSeen.clear();
        int cygnus = world.vessel("MV-3").getVesselId();
        List<String> measured = new ArrayList<>();

        long chat = afterCommit(() -> dave.chat().send(cygnus, "Report your position, please", null, null));
        measured.add("chat " + waitFor(firstSeen, FleetEventType.CHAT_MESSAGE, chat) + " ms");
        long voyage = afterCommit(() -> dave.voyages().planVoyage(cygnus, 0, world.port("DOH-1").getPortId(),
                FleetWorld.START));
        measured.add("voyage " + waitFor(firstSeen, FleetEventType.VOYAGE_CHANGED, voyage) + " ms");
        long incident = afterCommit(() -> {
            Incident draft = new Incident();
            draft.setIncidentType(IncidentType.MEDICAL);
            draft.setSeverity(IncidentSeverity.HIGH);
            draft.setDescription("Crew member injured");
            olga.incidents().reportIncident(draft);
        });
        measured.add("incident " + waitFor(firstSeen, FleetEventType.INCIDENT_REPORTED, incident) + " ms");

        for (String line : measured) {
            long ms = Long.parseLong(line.replaceAll("\\D", ""));
            assertTrue(ms <= POLL_LIMIT_MS, "NFR-02 needs at most " + POLL_LIMIT_MS + " ms; measured " + measured);
        }
    }

    /** Runs a change and returns the moment its transaction had committed. */
    private static long afterCommit(Runnable change) {
        change.run();
        return System.nanoTime();
    }

    /** Waits at most three polling cycles for the event and returns how long it took after the commit, in ms. */
    private static long waitFor(Map<FleetEventType, Long> firstSeen, FleetEventType type, long committedAt)
            throws InterruptedException {
        long deadline = System.nanoTime() + 3 * ChangePoller.INTERVAL_MS * 1_000_000;
        while (!firstSeen.containsKey(type) && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        Long seen = firstSeen.get(type);
        assertTrue(seen != null, type + " did not arrive within three polling cycles");
        return Math.max(0, (seen - committedAt) / 1_000_000);
    }
}
