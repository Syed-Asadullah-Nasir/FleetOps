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

/** Tracks when a Dispatcher was last present (FR-82). */
public class PresenceService implements AuthService.SessionListener {

    public static final Duration STILL_PRESENT = Duration.ofSeconds(45);

    private static final Logger LOGGER = Logger.getLogger(PresenceService.class.getName());

    private final PresenceRepository presence;
    private final AuthService auth;
    private final Clock clock;
    private volatile Optional<LocalDateTime> previous = Optional.empty();

    /** Creates the service and registers it with the authentication service. */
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

    /** Records that the logged-in Dispatcher is present now. */
    public void touch() {
        record(auth.currentUser());
    }

    /** Returns when a Dispatcher was last present before the current login (FR-82). */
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
