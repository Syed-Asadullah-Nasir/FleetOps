package com.fleetops.repository;

import java.time.LocalDateTime;
import java.util.Optional;

/** Where it is kept when a Dispatcher was last present (FR-82). */
public interface PresenceRepository {

    /** Returns the latest time any Dispatcher was present. */
    Optional<LocalDateTime> latestDispatcherPresence();

    /** Records that a user's window is open now. */
    void recordPresence(int userId, LocalDateTime at);
}
