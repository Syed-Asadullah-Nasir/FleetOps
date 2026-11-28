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

/**
 * Lets several application windows on one database see each other's changes (FR-43, NFR-02). The
 * {@link FleetEventPublisher} works inside one program, so a Dispatcher window would not hear what an Operator
 * window saved until it reloaded. The poller closes that gap: about once a second, on its own background thread,
 * it reads one cheap {@link ChangeStamp} and compares it with the previous one. For every group of records that
 * changed it publishes the same kind of event the screens already listen to, marked
 * {@linkplain FleetEvent#isExternal() external} so that services do not repeat their work. The screens reload as
 * they always do.
 *
 * <p>Rules:
 * <ul>
 *   <li>The first reading only becomes the baseline; nothing is announced for what was already there.</li>
 *   <li>A cycle is skipped if the previous probe is still running, so probes never pile up.</li>
 *   <li>The poller runs from login to logout ({@link #start()}, {@link #stop()}); it never touches the Swing
 *       thread (NFR-03).</li>
 *   <li>If the database is not reachable, the problem is logged once, not every second, the poller keeps
 *       trying, and when the database is back it carries on without any message to the user. Changes made
 *       meanwhile are announced then, because the baseline was kept (NFR-08).</li>
 *   <li>A new chat message is announced with the {@code ChatMessage}, loaded through a source that applies the
 *       user's permissions; every other event carries a {@link ChangeNotice}.</li>
 * </ul>
 * The window that made a change also sees it once more through the poller; the screens merge such bursts into
 * one reload, so this is harmless.
 */
public class ChangePoller {

    /** Milliseconds between two probes. One second keeps the cross-window delay within NFR-02. */
    public static final long INTERVAL_MS = 1000;

    /** How long {@link #stop()} waits for a probe in progress, in seconds. */
    static final long STOP_TIMEOUT_SECONDS = 3;

    private static final Logger LOGGER = Logger.getLogger(ChangePoller.class.getName());

    /** Where the poller gets the new chat messages from, normally {@code ChatService::messagesAfter}. */
    @FunctionalInterface
    public interface NewMessages {

        /**
         * Returns the messages saved after a given one that the current user may see.
         *
         * @param lastMessageId the id of the last message already seen
         * @return the newer messages, oldest first
         */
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

    /**
     * Creates a poller that has not started.
     *
     * @param probe reads the change stamp
     * @param messages loads new chat messages for the current user
     * @param events where the external events are published
     */
    public ChangePoller(ChangeStampRepository probe, NewMessages messages, FleetEventPublisher events) {
        this(probe, messages, events, ChangePoller::newExecutor);
    }

    /**
     * Creates a poller with its own executor supplier, so a test can run the cycles by hand.
     *
     * @param probe reads the change stamp
     * @param messages loads new chat messages for the current user
     * @param events where the external events are published
     * @param executors makes the single-threaded executor the cycles run on
     */
    ChangePoller(ChangeStampRepository probe, NewMessages messages, FleetEventPublisher events,
            Supplier<ScheduledExecutorService> executors) {
        this.probe = Objects.requireNonNull(probe, "probe");
        this.messages = Objects.requireNonNull(messages, "messages");
        this.events = Objects.requireNonNull(events, "events");
        this.executors = Objects.requireNonNull(executors, "executors");
    }

    /**
     * Starts polling, for a logged-in session. The first reading is the baseline. Nothing happens if the poller
     * is already running.
     */
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        last = null;
        databaseDown = false;
        executor = executors.get();
        executor.scheduleWithFixedDelay(this::pollOnce, 0, INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops polling, at logout or when the application closes, and waits a few seconds for a probe in progress.
     * Nothing happens if the poller is not running. It can be started again for the next session.
     */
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

    /**
     * Tells whether the database could be reached at the last reading, for the status bar. It is {@code true}
     * until a reading fails and again after the next one that works.
     *
     * @return {@code false} while the last reading failed
     */
    public boolean isDatabaseReachable() {
        return !databaseDown;
    }

    /**
     * Tells whether the poller is running.
     *
     * @return {@code true} between {@link #start()} and {@link #stop()}
     */
    public synchronized boolean isRunning() {
        return executor != null;
    }

    /**
     * One cycle: reads the stamp, compares it with the previous one and publishes what changed. Does nothing if
     * the previous cycle is still running. Any problem is logged once per outage and never thrown, so the
     * schedule goes on.
     */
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

    /** The events for what differs between two stamps; built before anything is published or remembered. */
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

    /** The new messages; a user who may not read chat (an Administrator) simply gets none. */
    private List<ChatMessage> newMessages(long lastSeenId) {
        try {
            return messages.after((int) lastSeenId);
        } catch (AccessDeniedException e) {
            return List.of();
        }
    }

    /** One daemon thread, so a forgotten poller never keeps the application alive. */
    private static ScheduledExecutorService newExecutor() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "fleetops-change-poller");
            thread.setDaemon(true);
            return thread;
        });
    }
}
