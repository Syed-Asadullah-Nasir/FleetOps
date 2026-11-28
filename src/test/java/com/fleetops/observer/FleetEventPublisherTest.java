package com.fleetops.observer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

@Tag("unit")
class FleetEventPublisherTest {

    private FleetEventPublisher publisher;
    private final List<LogRecord> logged = Collections.synchronizedList(new ArrayList<>());
    private final Handler logCapture = new Handler() {
        @Override
        public void publish(LogRecord record) {
            logged.add(record);
        }

        @Override
        public void flush() {
            // nothing to flush
        }

        @Override
        public void close() {
            // nothing to close
        }
    };
    private final Logger publisherLogger = Logger.getLogger(FleetEventPublisher.class.getName());

    @BeforeEach
    void setUp() {
        publisher = new FleetEventPublisher();
        publisherLogger.addHandler(logCapture);
        publisherLogger.setUseParentHandlers(false); // keep the deliberate failures out of the console
    }

    @AfterEach
    void tearDown() {
        publisherLogger.removeHandler(logCapture);
        publisherLogger.setUseParentHandlers(true);
    }

    private static FleetEvent event(String payload) {
        return new FleetEvent(FleetEventType.CHAT_MESSAGE, payload);
    }

    @Test
    void everySubscribedListenerReceivesTheEvent() {
        List<FleetEvent> first = new ArrayList<>();
        List<FleetEvent> second = new ArrayList<>();
        publisher.subscribe(first::add);
        publisher.subscribe(second::add);
        FleetEvent event = event("hello");

        publisher.publish(event);

        assertEquals(List.of(event), first);
        assertEquals(List.of(event), second);
        assertSame(event, first.get(0), "the same event object is handed to every listener");
    }

    @Test
    void listenersAreCalledInTheOrderTheySubscribed() {
        List<String> calls = new ArrayList<>();
        publisher.subscribe(e -> calls.add("A"));
        publisher.subscribe(e -> calls.add("B"));
        publisher.subscribe(e -> calls.add("C"));

        publisher.publish(event("x"));

        assertEquals(List.of("A", "B", "C"), calls);
    }

    @Test
    void eventsArriveInThePublishingOrder() {
        List<Object> payloads = new ArrayList<>();
        publisher.subscribe(e -> payloads.add(e.getPayload()));

        publisher.publish(event("one"));
        publisher.publish(event("two"));
        publisher.publish(event("three"));

        assertEquals(List.of("one", "two", "three"), payloads);
    }

    @Test
    void publishingWithoutListenersDoesNothing() {
        publisher.publish(event("nobody listens"));

        assertTrue(logged.isEmpty());
    }

    @Test
    void anUnsubscribedListenerGetsNoMoreEvents() {
        AtomicInteger count = new AtomicInteger();
        FleetEventListener listener = e -> count.incrementAndGet();
        publisher.subscribe(listener);
        publisher.publish(event("1"));

        publisher.unsubscribe(listener);
        publisher.publish(event("2"));

        assertEquals(1, count.get());
    }

    @Test
    void unsubscribingAnUnknownListenerChangesNothing() {
        AtomicInteger count = new AtomicInteger();
        publisher.subscribe(e -> count.incrementAndGet());

        publisher.unsubscribe(e -> { });
        publisher.publish(event("1"));

        assertEquals(1, count.get());
    }

    @Test
    void subscribingTheSameListenerTwiceStillDeliversOnce() {
        AtomicInteger count = new AtomicInteger();
        FleetEventListener listener = e -> count.incrementAndGet();
        publisher.subscribe(listener);
        publisher.subscribe(listener);

        publisher.publish(event("1"));
        publisher.unsubscribe(listener);
        publisher.publish(event("2"));

        assertEquals(1, count.get());
    }

    @Test
    void aListenerThatThrowsIsLoggedAndDoesNotStopTheOthers() {
        List<FleetEvent> received = new ArrayList<>();
        IllegalStateException failure = new IllegalStateException("screen is broken");
        publisher.subscribe(e -> {
            throw failure;
        });
        publisher.subscribe(received::add);
        FleetEvent event = new FleetEvent(FleetEventType.ALERT_RAISED, "alert text with detail 77");

        publisher.publish(event);

        assertEquals(List.of(event), received, "the listener after the broken one still gets the event");
        assertEquals(1, logged.size());
        LogRecord record = logged.get(0);
        assertEquals(Level.SEVERE, record.getLevel());
        assertSame(failure, record.getThrown());
        assertTrue(record.getMessage().contains("ALERT_RAISED"), record.getMessage());
        assertTrue(!record.getMessage().contains("detail 77"), "the payload content is not logged");
    }

    @Test
    void aFailingListenerDoesNotMakeThePublishingServiceFail() {
        publisher.subscribe(e -> {
            throw new UnsupportedOperationException("boom");
        });

        publisher.publish(event("x"));

        assertEquals(1, logged.size());
    }

    @Test
    void aFailingListenerIsStillCalledForLaterEvents() {
        AtomicInteger calls = new AtomicInteger();
        publisher.subscribe(e -> {
            calls.incrementAndGet();
            throw new IllegalStateException("always");
        });

        publisher.publish(event("1"));
        publisher.publish(event("2"));

        assertEquals(2, calls.get());
        assertEquals(2, logged.size());
    }

    @Test
    void aListenerCanUnsubscribeItselfWhileItIsBeingCalled() {
        List<String> calls = new ArrayList<>();
        FleetEventListener[] once = new FleetEventListener[1];
        once[0] = e -> {
            calls.add("once");
            publisher.unsubscribe(once[0]);
        };
        publisher.subscribe(once[0]);
        publisher.subscribe(e -> calls.add("always"));

        publisher.publish(event("1"));
        publisher.publish(event("2"));

        assertEquals(List.of("once", "always", "always"), calls);
        assertTrue(logged.isEmpty());
    }

    @Test
    void aListenerSubscribedDuringDeliveryOnlyGetsLaterEvents() {
        List<String> late = new ArrayList<>();
        publisher.subscribe(e -> publisher.subscribe(x -> late.add(String.valueOf(x.getPayload()))));

        publisher.publish(event("first"));
        assertTrue(late.isEmpty());
        publisher.publish(event("second"));

        assertEquals(List.of("second"), late);
    }

    @Test
    void deliveryHappensOnThePublishingThread() throws Exception {
        List<Thread> threads = Collections.synchronizedList(new ArrayList<>());
        publisher.subscribe(e -> threads.add(Thread.currentThread()));

        publisher.publish(event("here"));
        Thread other = new Thread(() -> publisher.publish(event("there")), "publisher-thread");
        other.start();
        other.join();

        assertEquals(List.of(Thread.currentThread(), other), threads);
    }

    @Test
    void aListenerMayPublishAnotherEvent() {
        List<Object> payloads = new ArrayList<>();
        publisher.subscribe(e -> {
            payloads.add(e.getPayload());
            if ("first".equals(e.getPayload())) {
                publisher.publish(event("second"));
            }
        });

        publisher.publish(event("first"));

        assertEquals(List.of("first", "second"), payloads);
    }

    @Test
    void manyThreadsMaySubscribeUnsubscribeAndPublishAtTheSameTime() throws Exception {
        int stableListeners = 5;
        int publishers = 8;
        int eventsPerThread = 500;
        AtomicInteger[] received = new AtomicInteger[stableListeners];
        for (int i = 0; i < stableListeners; i++) {
            AtomicInteger counter = new AtomicInteger();
            received[i] = counter;
            publisher.subscribe(e -> counter.incrementAndGet());
        }
        ExecutorService pool = Executors.newFixedThreadPool(publishers + 2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < publishers; t++) {
            futures.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < eventsPerThread; i++) {
                    publisher.publish(event("e" + i));
                }
                return null;
            }));
        }
        for (int t = 0; t < 2; t++) {
            futures.add(pool.submit(() -> {
                start.await();
                for (int i = 0; i < eventsPerThread; i++) {
                    FleetEventListener temporary = e -> { };
                    publisher.subscribe(temporary);
                    publisher.unsubscribe(temporary);
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        for (AtomicInteger counter : received) {
            assertEquals(publishers * eventsPerThread, counter.get());
        }
        assertTrue(logged.isEmpty(), "no listener failed: " + logged);
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> publisher.subscribe(null));
        assertThrows(NullPointerException.class, () -> publisher.unsubscribe(null));
        assertThrows(NullPointerException.class, () -> publisher.publish(null));
    }
}
