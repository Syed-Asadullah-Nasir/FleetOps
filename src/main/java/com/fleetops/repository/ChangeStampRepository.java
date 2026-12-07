package com.fleetops.repository;

/** Reads a fingerprint of the watched tables for the change poller (FR-43, NFR-02). */
public interface ChangeStampRepository {

    /** Reads the current fingerprint with one query. */
    ChangeStamp read();
}
