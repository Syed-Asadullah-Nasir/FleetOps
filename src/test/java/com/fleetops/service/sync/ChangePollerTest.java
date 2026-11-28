package com.fleetops.service.sync;

import static com.fleetops.service.sync.ChangeDetectorTest.stamp;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.observer.ChangeNotice;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.ChangeStamp;
import com.fleetops.repository.ChangeStampRepository;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The change poller (FR-43, NFR-02, NFR-08): baseline, events, skipped cycles, outages and its life cycle. */
@Tag("unit")
class ChangePollerTest {

    /** A probe that hands out prepared stamps, or fails for a prepared reading. */
    private static final class ScriptedProbe implements ChangeStampRepository {
        final Deque<Object> script = new ArrayDeque<>();
        final AtomicInteger reads = new AtomicInteger();

        @Override
        public ChangeStamp read() {
            reads.incrementAndGet();
            Object next = script.size() > 1 ? script.poll() : script.peek();
            if (next instanceof RuntimeException failure) {
                throw failure;
            }
            return (ChangeStamp) next;
        }
    }

    private final ScriptedProbe probe = new ScriptedProbe();
    private final List<FleetEvent> published = new ArrayList<>();
    private final List<LogRecord> logged = new ArrayList<>();
    private final List<Integer> asked = new ArrayList<>();
    private List<ChatMessage> newMessages = List.of();
    private RuntimeException messageFailure;
    private ChangePoller poller;
    private Handler logHandler;
    private final Logger logger = Logger.getLogger(ChangePoller.class.getName());

    @BeforeEach
    void setUp() {
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        poller = new ChangePoller(probe, after -> {
            asked.add(after);
            if (messageFailure != null) {
                throw messageFailure;
            }
            return newMessages;
        }, publisher);
        logHandler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(logHandler);
    }

    @AfterEach
    void tearDown() {
        logger.removeHandler(logHandler);
        poller.stop();
    }

    private static ChatMessage message(int id) {
        ChatMessage m = new ChatMessage(new Vessel("V-1", "Aurora", "Container", 9000, 5000, 0.5, 14, new GeoPoint(25, 55)),
                new User("dina", "h", "Dina", Role.DISPATCHER), "Hello");
        m.setMessageId(id);
        return m;
    }

    // --- baseline and events -------------------------------------------------------------------------

    @Test
    void theFirstReadingIsOnlyTheBaselineAndAnnouncesNothing() {
        probe.script.add(stamp(ChangeSource.ALERTS, 5));

        poller.pollOnce();

        assertTrue(published.isEmpty());
        assertEquals(1, probe.reads.get());
    }

    @Test
    void nothingChangedMeansNoEvent() {
        probe.script.add(stamp(ChangeSource.ALERTS, 5));
        poller.pollOnce();

        poller.pollOnce();
        poller.pollOnce();

        assertTrue(published.isEmpty());
    }

    @Test
    void eachChangedGroupGivesOneExternalEventWithANoticeOfThatGroup() {
        probe.script.add(stamp(ChangeSource.ALERTS, 1, ChangeSource.VESSELS, 1, ChangeSource.ZONES, 1));
        probe.script.add(stamp(ChangeSource.ALERTS, 2, ChangeSource.VESSELS, 1, ChangeSource.ZONES, 4,
                ChangeSource.REQUESTS, 1, ChangeSource.VOYAGES, 1, ChangeSource.PORTS, 1, ChangeSource.INCIDENTS, 1));
        poller.pollOnce();

        poller.pollOnce();

        assertEquals(List.of(FleetEventType.ALERT_RAISED, FleetEventType.INCIDENT_REPORTED,
                FleetEventType.INCIDENT_REPORTED, FleetEventType.VOYAGE_CHANGED, FleetEventType.ZONE_CHANGED,
                FleetEventType.PORT_CHANGED), published.stream().map(FleetEvent::getType).toList());
        assertTrue(published.stream().allMatch(FleetEvent::isExternal), "services must be able to ignore them");
        assertEquals(new ChangeNotice(ChangeSource.ALERTS), published.get(0).getPayload());
        assertEquals(new ChangeNotice(ChangeSource.ZONES), published.get(4).getPayload());
    }

    @Test
    void aChangeIsAnnouncedOnceAndTheNextCycleIsQuietAgain() {
        probe.script.add(stamp(ChangeSource.VESSELS, 1));
        probe.script.add(stamp(ChangeSource.VESSELS, 2));
        poller.pollOnce();

        poller.pollOnce();
        poller.pollOnce();

        assertEquals(1, published.size());
        assertEquals(FleetEventType.VESSEL_MOVED, published.get(0).getType());
    }

    // --- chat ----------------------------------------------------------------------------------------

    @Test
    void newChatMessagesAreAnnouncedWithTheMessageAsPayloadAskingAfterTheLastSeenId() {
        probe.script.add(stamp(ChangeSource.CHAT, 7));
        probe.script.add(stamp(ChangeSource.CHAT, 9));
        ChatMessage eight = message(8);
        ChatMessage nine = message(9);
        newMessages = List.of(eight, nine);
        poller.pollOnce();

        poller.pollOnce();

        assertEquals(List.of(7), asked);
        assertEquals(2, published.size());
        assertSame(eight, published.get(0).getPayload());
        assertSame(nine, published.get(1).getPayload());
        assertEquals(FleetEventType.CHAT_MESSAGE, published.get(0).getType());
        assertTrue(published.get(0).isExternal());
    }

    @Test
    void aUserWhoMayNotReadTheChatSimplyGetsNoChatEvents() {
        probe.script.add(stamp(ChangeSource.CHAT, 1, ChangeSource.ALERTS, 1));
        probe.script.add(stamp(ChangeSource.CHAT, 2, ChangeSource.ALERTS, 2));
        messageFailure = new AccessDeniedException("no chat for you");
        poller.pollOnce();

        poller.pollOnce();

        assertEquals(List.of(FleetEventType.ALERT_RAISED), published.stream().map(FleetEvent::getType).toList());
        assertTrue(logged.isEmpty(), "not an outage");
    }

    @Test
    void ifTheMessagesCannotBeLoadedNothingIsLostAndTheNextCycleTriesAgain() {
        probe.script.add(stamp(ChangeSource.CHAT, 1));
        probe.script.add(stamp(ChangeSource.CHAT, 2));
        messageFailure = new FleetOpsException("database hiccup");
        poller.pollOnce();

        poller.pollOnce();
        assertTrue(published.isEmpty());

        messageFailure = null;
        newMessages = List.of(message(2));
        poller.pollOnce();
        assertEquals(1, published.size());
    }

    // --- one probe at a time -------------------------------------------------------------------------

    @Test
    void aCycleIsSkippedWhileThePreviousProbeIsStillRunning() throws Exception {
        CountDownLatch inProbe = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger reads = new AtomicInteger();
        FleetEventPublisher publisher = new FleetEventPublisher();
        ChangePoller slow = new ChangePoller(() -> {
            reads.incrementAndGet();
            inProbe.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return stamp();
        }, after -> List.of(), publisher);
        Thread first = new Thread(slow::pollOnce);
        first.start();
        assertTrue(inProbe.await(5, TimeUnit.SECONDS));

        slow.pollOnce();
        slow.pollOnce();

        assertEquals(1, reads.get(), "no second probe while the first one runs");
        release.countDown();
        first.join(5000);
        slow.pollOnce();
        assertEquals(2, reads.get(), "after it finished, polling goes on");
    }

    // --- outage and recovery (NFR-08) ----------------------------------------------------------------

    @Test
    void anOutageIsLoggedOnceNotEveryCycle() {
        probe.script.add(new FleetOpsException("The changes could not be read because of a database problem."));

        for (int i = 0; i < 10; i++) {
            poller.pollOnce();
        }

        assertEquals(10, probe.reads.get(), "it keeps trying");
        assertEquals(1, logged.stream().filter(r -> r.getLevel() == Level.WARNING).count());
        assertTrue(published.isEmpty());
    }

    @Test
    void whenTheDatabaseIsBackItRecoversQuietlyAndAnnouncesWhatChangedMeanwhile() {
        FleetOpsException down = new FleetOpsException("down");
        probe.script.add(stamp(ChangeSource.ALERTS, 1));
        poller.pollOnce();
        probe.script.clear();
        probe.script.add(down);
        probe.script.add(down);
        poller.pollOnce();
        poller.pollOnce();
        probe.script.clear();
        probe.script.add(stamp(ChangeSource.ALERTS, 3));

        poller.pollOnce();
        poller.pollOnce();

        assertEquals(1, published.size(), "the alert saved during the outage is announced once, now");
        assertEquals(FleetEventType.ALERT_RAISED, published.get(0).getType());
        List<Level> levels = logged.stream().map(LogRecord::getLevel).toList();
        assertEquals(List.of(Level.WARNING, Level.INFO), levels, "one warning at the start, one note at the end");
    }

    @Test
    void theDatabaseCountsAsReachableUntilAReadingFailsAndAgainAfterOneThatWorks() {
        assertTrue(poller.isDatabaseReachable());
        probe.script.add(new FleetOpsException("down"));
        poller.pollOnce();
        assertFalse(poller.isDatabaseReachable());
        probe.script.clear();
        probe.script.add(stamp());

        poller.pollOnce();

        assertTrue(poller.isDatabaseReachable());
    }

    @Test
    void aSecondOutageIsLoggedAgainAfterARecovery() {
        probe.script.add(new FleetOpsException("down"));
        poller.pollOnce();
        poller.pollOnce();
        probe.script.clear();
        probe.script.add(stamp());
        poller.pollOnce();
        probe.script.clear();
        probe.script.add(new FleetOpsException("down again"));

        poller.pollOnce();
        poller.pollOnce();

        assertEquals(2, logged.stream().filter(r -> r.getLevel() == Level.WARNING).count());
    }

    @Test
    void aFailureWhileThereIsNoBaselineYetKeepsWaitingForOne() {
        probe.script.add(new FleetOpsException("down"));
        poller.pollOnce();
        probe.script.clear();
        probe.script.add(stamp(ChangeSource.ALERTS, 4));

        poller.pollOnce();

        assertTrue(published.isEmpty(), "the first good reading is the baseline");
    }

    // --- life cycle (start at login, stop at logout and on close) ------------------------------------

    private static final class Scheduler {
        final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        int made;
    }

    private ChangePoller withMockExecutor(Scheduler scheduler) {
        FleetEventPublisher publisher = new FleetEventPublisher();
        publisher.subscribe(published::add);
        return new ChangePoller(probe, after -> List.of(), publisher, () -> {
            scheduler.made++;
            return scheduler.executor;
        });
    }

    @Test
    void startSchedulesOneCycleASecondWithAFixedDelayAndStartingTwiceDoesNothing() {
        Scheduler scheduler = new Scheduler();
        ChangePoller started = withMockExecutor(scheduler);

        started.start();
        started.start();

        assertTrue(started.isRunning());
        assertEquals(1, scheduler.made);
        verify(scheduler.executor).scheduleWithFixedDelay(any(Runnable.class), eq(0L), eq(ChangePoller.INTERVAL_MS),
                eq(TimeUnit.MILLISECONDS));
        assertEquals(1000, ChangePoller.INTERVAL_MS, "NFR-02: within 1 second");
    }

    @Test
    void stopShutsTheExecutorDownAndIsSafeToRepeatAndTheSessionCanStartAgain() throws Exception {
        Scheduler scheduler = new Scheduler();
        when(scheduler.executor.awaitTermination(anyLong(), any())).thenReturn(true);
        ChangePoller started = withMockExecutor(scheduler);
        started.start();

        started.stop();
        started.stop();

        assertFalse(started.isRunning());
        verify(scheduler.executor).shutdownNow();
        started.start();
        assertEquals(2, scheduler.made);
        assertTrue(started.isRunning());
    }

    @Test
    void stopWithoutStartDoesNothing() {
        Scheduler scheduler = new Scheduler();

        withMockExecutor(scheduler).stop();

        verify(scheduler.executor, never()).shutdownNow();
    }

    @Test
    void aNewSessionStartsWithAFreshBaselineSoOldChangesAreNotAnnounced() throws Exception {
        Scheduler scheduler = new Scheduler();
        when(scheduler.executor.awaitTermination(anyLong(), any())).thenReturn(true);
        ChangePoller session = withMockExecutor(scheduler);
        probe.script.add(stamp(ChangeSource.ALERTS, 1));
        session.start();
        ArgumentCaptor<Runnable> cycle = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler.executor).scheduleWithFixedDelay(cycle.capture(), eq(0L), anyLong(), any());
        cycle.getValue().run();
        session.stop();
        probe.script.clear();
        probe.script.add(stamp(ChangeSource.ALERTS, 9));

        session.start();
        cycle.getValue().run();

        assertEquals(2, probe.reads.get());
        assertTrue(published.isEmpty(), "the first reading of a session is its baseline");
        probe.script.clear();
        probe.script.add(stamp(ChangeSource.ALERTS, 10));
        cycle.getValue().run();
        assertEquals(1, published.size());
    }

    @Test
    void theRealExecutorRunsInABackgroundDaemonThread() throws Exception {
        CountDownLatch read = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        ChangePoller real = new ChangePoller(() -> {
            threads.add(Thread.currentThread());
            read.countDown();
            return stamp();
        }, after -> List.of(), new FleetEventPublisher());

        real.start();
        assertTrue(read.await(5, TimeUnit.SECONDS));
        real.stop();

        assertFalse(real.isRunning());
        assertEquals("fleetops-change-poller", threads.get(0).getName());
        assertTrue(threads.get(0).isDaemon());
    }
}
