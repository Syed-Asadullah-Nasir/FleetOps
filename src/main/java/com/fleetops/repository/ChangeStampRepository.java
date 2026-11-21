package com.fleetops.repository;

/**
 * Reads a fingerprint of the watched tables with as little database work as possible, so that the change
 * poller can look for changes made in other windows about once a second (FR-43, NFR-02). It is read-only and
 * does not extend {@link Repository}, because it stores nothing.
 */
public interface ChangeStampRepository {

    /**
     * Reads the current fingerprint with one query.
     *
     * @return the stamp
     * @throws com.fleetops.exception.FleetOpsException if the database cannot be reached
     */
    ChangeStamp read();
}
