package com.fleetops.service.auth;

import com.fleetops.domain.model.User;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.UserRepository;
import com.fleetops.security.PasswordHasher;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Logs users in and out and remembers who is logged in (FR-01, FR-06).
 *
 * <p>After {@value #MAX_FAILED_ATTEMPTS} wrong passwords for the same account the account is
 * blocked for 5 minutes (NFR-27); the counter is stored with the account, so it survives a restart
 * and applies to every screen. The service never says whether a user name exists: an unknown user
 * and a wrong password give the same message, and both take the same time to answer.
 */
public class AuthService {

    /** Number of wrong passwords in a row that blocks an account (NFR-27). */
    public static final int MAX_FAILED_ATTEMPTS = 5;

    /** How long a blocked account stays blocked (NFR-27). */
    public static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    /** The message for an unknown user or a wrong password. */
    public static final String INVALID_CREDENTIALS = "Invalid username or password.";

    private final UserRepository users;
    private final PasswordHasher hasher;
    /** Where the time of a block comes from (NFR-27); the system clock unless a test gives another. */
    private final Clock clock;
    /** A hash that is checked when the user name is unknown, so unknown users cost the same time. */
    private final String timingHash;
    private volatile User current;
    private final java.util.List<SessionListener> sessionListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Told when somebody logs in and just before somebody logs out; for example {@link PresenceService} (FR-82). */
    public interface SessionListener {

        /**
         * Called after a successful login, on the thread that logged in.
         *
         * @param user the user who logged in
         */
        void loggedIn(User user);

        /**
         * Called at logout, while the user is still the current user.
         *
         * @param user the user who is logging out
         */
        void loggingOut(User user);
    }

    /**
     * Adds a listener that is told about logins and logouts. A listener that throws is logged and does not stop
     * the login or the logout.
     *
     * @param listener the listener
     */
    public void addSessionListener(SessionListener listener) {
        sessionListeners.add(java.util.Objects.requireNonNull(listener, "listener"));
    }

    /**
     * Creates the service with the system clock.
     *
     * @param users where accounts are stored
     * @param hasher checks passwords against their stored hashes
     */
    public AuthService(UserRepository users, PasswordHasher hasher) {
        this(users, hasher, Clock.systemDefaultZone());
    }

    /**
     * Creates the service with a given clock, so the 5-minute block of NFR-27 can be checked without waiting.
     *
     * @param users where accounts are stored
     * @param hasher checks passwords against their stored hashes
     * @param clock the clock that decides when a block starts and ends
     */
    public AuthService(UserRepository users, PasswordHasher hasher, Clock clock) {
        this.users = Objects.requireNonNull(users, "users");
        this.hasher = Objects.requireNonNull(hasher, "hasher");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.timingHash = hasher.hash("password that no account has");
    }

    /**
     * Logs a user in. The order of the checks is: required fields, unknown user, blocked account,
     * wrong password, deactivated account. A deactivated account is only reported after the right
     * password was given, so the message cannot be used to find out which user names exist.
     *
     * @param username the user name; surrounding spaces are ignored
     * @param password the password
     * @return the logged-in user
     * @throws ValidationException if the user name or the password is empty
     * @throws AuthenticationException if the login is refused (wrong data, blocked or deactivated account)
     */
    public User login(String username, String password) {
        if (username == null || username.isBlank()) {
            throw new ValidationException("username", "Please enter your user name.");
        }
        if (password == null || password.isEmpty()) {
            throw new ValidationException("password", "Please enter your password.");
        }
        User user = users.findByUsername(username.trim());
        if (user == null) {
            hasher.verify(password, timingHash);
            throw new AuthenticationException(INVALID_CREDENTIALS);
        }
        if (user.isLocked(now())) {
            throw new AuthenticationException(blockedMessage(user));
        }
        if (!hasher.verify(password, user.getPasswordHash())) {
            registerFailure(user);
            throw new AuthenticationException(user.isLocked(now()) ? blockedMessage(user) : INVALID_CREDENTIALS);
        }
        if (!user.isActive()) {
            throw new AuthenticationException("This account is deactivated. Please contact an Administrator.");
        }
        current = clearFailures(user);
        notifyListeners(listener -> listener.loggedIn(current));
        return current;
    }

    /**
     * Logs the current user out (FR-06). Does nothing if nobody is logged in.
     */
    public void logout() {
        User leaving = current;
        if (leaving != null) {
            notifyListeners(listener -> listener.loggingOut(leaving));
        }
        current = null;
    }

    private void notifyListeners(java.util.function.Consumer<SessionListener> call) {
        for (SessionListener listener : sessionListeners) {
            try {
                call.accept(listener);
            } catch (RuntimeException e) {
                java.util.logging.Logger.getLogger(AuthService.class.getName())
                        .log(java.util.logging.Level.WARNING, "A session listener failed", e);
            }
        }
    }

    /**
     * Returns the logged-in user.
     *
     * @return the user, or {@code null} if nobody is logged in
     */
    public User currentUser() {
        return current;
    }

    /**
     * Counts a wrong password. The fifth wrong password in a row blocks the account for
     * {@link #LOCK_DURATION} and starts the count again, so the user has a fresh set of tries when
     * the block ends.
     */
    private void registerFailure(User user) {
        int attempts = user.getFailedAttempts() + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            user.setLockedUntil(now().plus(LOCK_DURATION));
            user.setFailedAttempts(0);
        } else {
            user.setLockedUntil(null);
            user.setFailedAttempts(attempts);
        }
        try {
            users.save(user);
        } catch (ConcurrentUpdateException e) {
            // Another attempt for the same account was saved at the same moment and has been counted;
            // this login is refused either way.
        }
    }

    private User clearFailures(User user) {
        if (user.getFailedAttempts() == 0 && user.getLockedUntil() == null) {
            return user;
        }
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        try {
            return users.save(user);
        } catch (ConcurrentUpdateException e) {
            // The account was changed at the same moment; log in with the stored version.
            User stored = users.findByUsername(user.getUsername());
            return stored != null ? stored : user;
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private String blockedMessage(User user) {
        long seconds = Math.max(1, Duration.between(now(), user.getLockedUntil()).toSeconds());
        long minutes = (seconds + 59) / 60;
        return "This account is blocked after too many failed logins. Please try again in " + minutes
                + (minutes == 1 ? " minute." : " minutes.");
    }
}
