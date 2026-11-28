package com.fleetops.service.auth;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.User;
import com.fleetops.repository.PresenceRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps track of when a Dispatcher was last present, so that FR-82 can highlight the help requests that were
 * created while no Dispatcher was logged in. There is no table of sessions and several program windows share one
 * database, so presence is a time: it is set when a Dispatcher logs in, refreshed every 30 seconds by the
 * reminder heartbeat, and set again at logout. At login the latest time of any Dispatcher is remembered as
 * {@link #previousPresence()}: a help request created after it was created while nobody was there. If that time
 * is only a few seconds old ({@link #STILL_PRESENT}, a little more than one heartbeat), another Dispatcher is
 * logged in right now and nothing was missed, so the time is taken as now. A Dispatcher who closes the program
 * without logging out is therefore noticed to be gone only after that time.
 *
 * <p>The service listens to {@link AuthService}, so it needs no call from the screens. Only Dispatchers count; the
 * time is kept by {@link PresenceRepository}. A database problem is logged and never stops a login or a logout;
 * without a recorded time every open request is highlighted, which is the safe reading.
 */
public class PresenceService implements AuthService.SessionListener {

    /**
     * How old the latest presence may be for that Dispatcher to count as still logged in: one and a half times the
     * 30-second reminder heartbeat that refreshes it.
     */
    public static final Duration STILL_PRESENT = Duration.ofSeconds(45);

    private static final Logger LOGGER = Logger.getLogger(PresenceService.class.getName());

    private final PresenceRepository presence;
    private final AuthService auth;
    private final Clock clock;
    private volatile Optional<LocalDateTime> previous = Optional.empty();

    /**
     * Creates the service and registers it with the authentication service.
     *
     * @param presence where the time is kept
     * @param auth who is logged in; the service listens to its logins and logouts
     * @param clock where the current time comes from
     */
    public PresenceService(PresenceRepository presence, AuthService auth, Clock clock) {
        this.presence = Objects.requireNonNull(presence, "presence");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.clock = Objects.requireNonNull(clock, "clock");
        auth.addSessionListener(this);
    }

    @Override
    public void loggedIn(User user) {
        if (!isDispatcher(user)) {
            return;
        }
        try {
            LocalDateTime now = now();
            previous = presence.latestDispatcherPresence()
                    .map(seen -> Duration.between(seen, now).compareTo(STILL_PRESENT) <= 0 ? now : seen);
            presence.recordPresence(user.getUserId(), now);
        } catch (RuntimeException e) {
            previous = Optional.empty();
            LOGGER.log(Level.WARNING, "The presence of the Dispatcher could not be recorded; every open help request "
                    + "will be highlighted at login", e);
        }
    }

    @Override
    public void loggingOut(User user) {
        record(user);
    }

    /**
     * Records that the logged-in Dispatcher is present now. Called by the reminder heartbeat. Does nothing for
     * any other role or when nobody is logged in.
     */
    public void touch() {
        record(auth.currentUser());
    }

    /**
     * Returns the latest time a Dispatcher was present before the current Dispatcher logged in: help requests
     * created after it were created while no Dispatcher was logged in (FR-82).
     *
     * @return the time, or empty if no Dispatcher was recorded before (or it could not be read), in which case
     *         every open help request counts
     */
    public Optional<LocalDateTime> previousPresence() {
        return previous;
    }

    private void record(User user) {
        if (!isDispatcher(user)) {
            return;
        }
        try {
            presence.recordPresence(user.getUserId(), now());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "The presence of the Dispatcher could not be recorded", e);
        }
    }

    private static boolean isDispatcher(User user) {
        return user != null && user.hasRole(Role.DISPATCHER);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
