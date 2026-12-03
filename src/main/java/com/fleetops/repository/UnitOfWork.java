package com.fleetops.repository;

import java.util.function.Supplier;

/** Runs several repository calls as one database transaction (NFR-07, FR-86). */
public interface UnitOfWork {

    /** Runs work in one transaction. */
    <T> T inTransaction(Supplier<T> work);

    /** Runs an action after the current transaction has committed. */
    void afterCommit(Runnable action);
}
