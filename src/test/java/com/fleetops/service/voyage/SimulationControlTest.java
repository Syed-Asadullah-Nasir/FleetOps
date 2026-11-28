package com.fleetops.service.voyage;

import static com.fleetops.service.voyage.RoutingServiceTest.p;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.alert.AlertService;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Starting, stopping and speeding up the clock, and the reminder heartbeat (FR-57, FR-82, FR-87).
 * The executors are handed in by the test, so the scheduled beats can be run by hand.
 */
@Tag("unit")
class SimulationControlTest extends VoyageServiceFixture {

    private final Deque<ScheduledExecutorService> nextExecutors = new ArrayDeque<>();
    private final List<ScheduledExecutorService> createdExecutors = new ArrayList<>();
    private AlertService alerts;
    private SimulationService simulation;

    @BeforeEach
    void createTheClock() {
        alerts = mock(AlertService.class);
        simulation = new SimulationService(voyages, vessels, service, fuel, alerts, work, publisher, auth, clock, () -> {
            ScheduledExecutorService executor = nextExecutors.isEmpty() ? mock(ScheduledExecutorService.class) : nextExecutors.poll();
            createdExecutors.add(executor);
            return executor;
        });
    }

    /** The task the clock scheduled on its executor. */
    private Runnable scheduledTask(ScheduledExecutorService executor, long period) {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).scheduleAtFixedRate(task.capture(), eq(period), eq(period), eq(TimeUnit.SECONDS));
        return task.getValue();
    }

    private Voyage aVoyageUnderWay() {
        Voyage voyage = voyages.save(new Voyage(vessel, west, east, DISPATCHER, DEPARTURE));
        voyage.setRoute(new ArrayList<>(List.of(new Waypoint(0, p(2, 1), false), new Waypoint(1, p(2, 9), false))));
        voyage.setRouteStatus(RouteStatus.ROUTED);
        voyage.setStatus(VoyageStatus.IN_TRANSIT);
        vessel.setStatus(VesselStatus.ON_VOYAGE);
        vessel.moveTo(p(2, 1), clock.localNow());
        return voyage;
    }

    // --- paused at start-up (FR-87) ------------------------------------------------------------------

    @Test
    void theClockStartsPausedAtTheDefaultSpeedWithoutAnyThread() {
        assertFalse(simulation.isRunning());
        assertEquals(SimulationService.DEFAULT_SPEED, simulation.getSpeed());
        assertTrue(createdExecutors.isEmpty());
    }

    @Test
    void aNewClockContinuesFromTheStoredPositions() {
        aVoyageUnderWay();
        vessel.moveTo(p(2, 5), clock.localNow());   // where the previous run left it

        simulation.tick();

        assertTrue(vessel.getPosition().getLng() > 5, "it goes on from the stored position, not from the origin");
    }

    // --- start, stop, resume (FR-57) -----------------------------------------------------------------

    @Test
    void startingSchedulesABeatEverySecondThatMovesTheVessels() {
        aVoyageUnderWay();

        simulation.start();

        assertTrue(simulation.isRunning());
        Runnable beat = scheduledTask(createdExecutors.get(0), SimulationService.TICK_SECONDS);
        beat.run();
        assertTrue(vessel.getPosition().getLng() > 1, "a beat moved the vessel");
    }

    @Test
    void startingTwiceKeepsOneExecutor() {
        simulation.start();
        simulation.start();

        assertEquals(1, createdExecutors.size());
    }

    @Test
    void stoppingShutsTheExecutorDownAndInterruptsABeatThatDoesNotFinish() throws Exception {
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        when(executor.awaitTermination(anyLong(), any())).thenReturn(false);
        nextExecutors.add(executor);
        simulation.start();

        simulation.stop();

        assertFalse(simulation.isRunning());
        verify(executor).shutdown();
        verify(executor).awaitTermination(5, TimeUnit.SECONDS);
        verify(executor).shutdownNow();
    }

    @Test
    void stoppingAfterTheBeatFinishedDoesNotInterrupt() throws Exception {
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        when(executor.awaitTermination(anyLong(), any())).thenReturn(true);
        nextExecutors.add(executor);
        simulation.start();

        simulation.stop();

        verify(executor).shutdown();
        verify(executor, never()).shutdownNow();
    }

    @Test
    void stopReallyTerminatesARealExecutor() {
        ScheduledExecutorService real = Executors.newSingleThreadScheduledExecutor();
        nextExecutors.add(real);
        simulation.start();

        simulation.stop();

        assertTrue(real.isShutdown());
        assertTrue(real.isTerminated(), "the periodic beat was cancelled and the thread ended");
    }

    @Test
    void stoppingAClockThatDoesNotRunDoesNothing() {
        assertDoesNotThrow(() -> simulation.stop());
        assertTrue(createdExecutors.isEmpty());
    }

    @Test
    void resumingAfterAStopStartsANewExecutor() {
        simulation.start();
        simulation.stop();

        simulation.resume();

        assertTrue(simulation.isRunning());
        assertEquals(2, createdExecutors.size());
        verify(createdExecutors.get(0)).shutdown();
    }

    @Test
    void aFailingBeatIsLoggedSoTheNextBeatsStillRun() {
        simulation.start();
        Runnable beat = scheduledTask(createdExecutors.get(0), SimulationService.TICK_SECONDS);
        when(voyages.findActive()).thenThrow(new IllegalStateException("database gone"));

        assertDoesNotThrow(beat::run);
    }

    // --- speed (FR-57) -------------------------------------------------------------------------------

    @Test
    void theSpeedMustBeFromOneToThreeThousandSixHundred() {
        for (double wrong : new double[] {0, 0.5, -1, 3600.0001, Double.NaN, Double.POSITIVE_INFINITY}) {
            ValidationException e = assertThrows(ValidationException.class, () -> simulation.setSpeed(wrong));
            assertEquals("speed", e.getField());
        }
        simulation.setSpeed(1);
        assertEquals(1.0, simulation.getSpeed());
        simulation.setSpeed(3600);
        assertEquals(3600.0, simulation.getSpeed());
    }

    @Test
    void aFasterClockMovesTheVesselsFartherPerBeat() {
        aVoyageUnderWay();
        simulation.setSpeed(1200);   // twice the default: twenty simulated minutes per beat

        simulation.tick();

        assertEquals(2 * 14.0 / 6, p(2, 1).distanceNmTo(vessel.getPosition()), 1e-4);
    }

    // --- roles (NFR-11) ------------------------------------------------------------------------------

    @Test
    void onlyDispatchersControlTheClock() {
        for (User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> simulation.start());
            assertThrows(AccessDeniedException.class, () -> simulation.resume());
            assertThrows(AccessDeniedException.class, () -> simulation.stop());
            assertThrows(AccessDeniedException.class, () -> simulation.setSpeed(60));
        }
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> simulation.start());
        assertTrue(createdExecutors.isEmpty());
        assertEquals(SimulationService.DEFAULT_SPEED, simulation.getSpeed());
    }

    // --- heartbeat for reminders (FR-82) -------------------------------------------------------------

    @Test
    void theHeartbeatChecksRemindersWhileTheClockIsStopped() {
        simulation.startHeartbeat();
        Runnable check = scheduledTask(createdExecutors.get(0), SimulationService.HEARTBEAT_SECONDS);
        clock.advance(Duration.ofMinutes(20));

        check.run();

        assertFalse(simulation.isRunning());
        verify(alerts).remindUnansweredHelpRequests(clock.localNow());
    }

    @Test
    void theHeartbeatDoesNothingWhileNobodyIsLoggedIn() {
        when(auth.currentUser()).thenReturn(null);

        simulation.checkReminders();

        verify(alerts, never()).remindUnansweredHelpRequests(any());
    }

    @Test
    void onlyADispatchersWindowRunsTheReminderCheck() {
        for (User other : List.of(ADMIN, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);

            simulation.checkReminders();
        }

        verify(alerts, never()).remindUnansweredHelpRequests(any());
    }

    @Test
    void theDispatcherBeatRunsWithTheHeartbeatOfADispatcherOnly() {
        java.util.concurrent.atomic.AtomicInteger beats = new java.util.concurrent.atomic.AtomicInteger();
        simulation.setDispatcherBeat(beats::incrementAndGet);

        simulation.checkReminders();
        when(auth.currentUser()).thenReturn(OPERATOR);
        simulation.checkReminders();
        when(auth.currentUser()).thenReturn(null);
        simulation.checkReminders();

        assertEquals(1, beats.get(), "only while a Dispatcher is logged in");
    }

    @Test
    void aFailingDispatcherBeatDoesNotStopTheReminders() {
        simulation.setDispatcherBeat(() -> {
            throw new IllegalStateException("no column");
        });

        assertDoesNotThrow(() -> simulation.checkReminders());

        verify(alerts).remindUnansweredHelpRequests(any());
    }

    @Test
    void aFailingReminderCheckDoesNotStopTheHeartbeat() {
        when(alerts.remindUnansweredHelpRequests(any())).thenThrow(new IllegalStateException("database gone"));

        assertDoesNotThrow(() -> simulation.checkReminders());
    }

    @Test
    void theHeartbeatHasItsOwnExecutorThatStoppingTheClockDoesNotTouch() {
        simulation.startHeartbeat();
        simulation.startHeartbeat();
        simulation.start();
        simulation.stop();

        assertEquals(2, createdExecutors.size(), "one for the heartbeat, one for the clock");
        verify(createdExecutors.get(0), never()).shutdown();

        simulation.shutdownHeartbeat();
        verify(createdExecutors.get(0)).shutdown();
        assertDoesNotThrow(() -> simulation.shutdownHeartbeat());
    }
}
