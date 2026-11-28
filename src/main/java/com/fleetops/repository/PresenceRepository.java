package com.fleetops.repository;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Where it is kept when a Dispatcher was last present (FR-82). It is not part of the entity model: the time is
 * not versioned and a heartbeat writes it every 30 seconds, so it must never conflict with an edit of the account
 * (FR-83).
 */
public interface PresenceRepository {

    /**
     * Returns the latest time any Dispatcher was present.
     *
     * @return the time, or empty if no Dispatcher has been recorded yet
     */
    Optional<LocalDateTime> latestDispatcherPresence();

    /**
     * Records that a user's window is open now.
     *
     * @param userId the user
     * @param at the time
     */
    void recordPresence(int userId, LocalDateTime at);
}
