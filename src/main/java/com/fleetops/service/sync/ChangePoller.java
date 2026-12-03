package com.fleetops.service.sync;

import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.observer.ChangeNotice;
import com.fleetops.observer.FleetEvent;
import com.fleetops.observer.FleetEventPublisher;
import com.fleetops.observer.FleetEventType;
import com.fleetops.repository.ChangeStamp;
import com.fleetops.repository.ChangeStampRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Lets several application windows on one database see each other's changes (FR-43, NFR-02). */
public class ChangePoller {

    public static final long INTERVAL_MS = 1000;
    static final long STOP_TIMEOUT_SECONDS = 3;

    private static final Logger LOGGER = Logger.getLogger(ChangePoller.class.getName());

    /** Where the poller gets the new chat messages from, normally ChatService::messagesAfter. */
    @FunctionalInterface
    public interface NewMessages {

        /** Returns the messages saved after a given one that the current user may see. */
        List<ChatMessage> after(int lastMessageId);
    }

    private final ChangeStampRepository probe;
    private final NewMessages messages;
    private final FleetEventPublisher events;
    private final Supplier<ScheduledExecutorService> executors;
    private final AtomicBoolean probing = new AtomicBoolean();
    private ScheduledExecutorService executor;
    private volatile ChangeStamp last;
    private volatile boolean databaseDown;

    /** Creates a poller that has not started. */
    public ChangePoller(ChangeStampRepository probe, NewMessages messages, FleetEventPublisher events) {
        this(probe, messages, events, ChangePoller::newExecutor);
    }

    ChangePoller(ChangeStampRepository probe, NewMessages messages, FleetEventPublisher events,
            Supplier<ScheduledExecutorService> executors) {
        this.probe = Objects.requireNonNull(probe, "probe");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.events = Objects.requireNonNull(events, "events");
        this.executors = Objects.requireNonNull(executors, "executors");
    }

    /** Starts polling, for a logged-in session. */
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        last = null;
        databaseDown = false;
        executor = executors.get();
        executor.scheduleWithFixedDelay(this::pollOnce, 0, INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    /** Stops polling, at logout or when the application closes, and waits a few seconds for a probe in progress. */
    public void stop() {
        ScheduledExecutorService stopping;
        synchronized (this) {
            stopping = executor;
            executor = null;
        }
        if (stopping == null) {
            return;
        }
        stopping.shutdownNow();
        try {
            if (!stopping.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                LOGGER.warning("The change poller did not stop within " + STOP_TIMEOUT_SECONDS + " seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        last = null;
    }

    /** Tells whether the database could be reached at the last reading, for the status bar. */
    public boolean isDatabaseReachable() {
        return !databaseDown;
    }

    /** Tells whether the poller is running. */
    public synchronized boolean isRunning() {
        return executor != null;
    }

    void pollOnce() {
        if (!probing.compareAndSet(false, true)) {
            return;
        }
        try {
            ChangeStamp now = probe.read();
            ChangeStamp before = last;
            List<FleetEvent> news = before == null ? List.of() : eventsBetween(before, now);
            last = now;
            news.forEach(events::publish);
            if (databaseDown) {
                databaseDown = false;
                LOGGER.info("The change poller reached the database again");
            }
        } catch (RuntimeException e) {
            if (!databaseDown) {
                databaseDown = true;
                LOGGER.log(Level.WARNING, "The change poller could not read the database; it keeps trying "
                        + "and stays quiet until the database is back", e);
            }
        } finally {
            probing.set(false);
        }
    }

    private List<FleetEvent> eventsBetween(ChangeStamp before, ChangeStamp now) {
        List<FleetEvent> news = new ArrayList<>();
        for (ChangeSource source : ChangeDetector.changed(before, now)) {
            FleetEventType type = ChangeDetector.eventTypeOf(source);
            if (source == ChangeSource.CHAT) {
                newMessages(before.mark(ChangeSource.CHAT).maxId()).forEach(m ->
                        news.add(FleetEvent.external(type, m)));
            } else {
                news.add(FleetEvent.external(type, new ChangeNotice(source)));
            }
        }
        return news;
    }

    private List<ChatMessage> newMessages(long lastSeenId) {
        try {
            return messages.after((int) lastSeenId);
        } catch (AccessDeniedException e) {
            return List.of();
        }
    }

    private static ScheduledExecutorService newExecutor() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "fleetops-change-poller");
            thread.setDaemon(true);
            return thread;
        });
    }
}
