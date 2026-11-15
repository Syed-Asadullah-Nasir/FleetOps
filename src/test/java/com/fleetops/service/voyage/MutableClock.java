package com.fleetops.service.voyage;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that only moves when a test says so, so no real time has to pass. */
final class MutableClock extends Clock {

    private Instant now;

    /**
     * Creates the clock at a given time (UTC).
     *
     * @param start the starting time
     */
    MutableClock(LocalDateTime start) {
        this.now = start.toInstant(ZoneOffset.UTC);
    }

    /** Moves the clock forward. */
    void advance(Duration duration) {
        now = now.plus(duration);
    }

    /** The current time as a local date-time (UTC). */
    LocalDateTime localNow() {
        return LocalDateTime.ofInstant(now, ZoneOffset.UTC);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return now;
    }
}
