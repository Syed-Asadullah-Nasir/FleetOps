package com.fleetops.repository;

import java.util.function.Supplier;

/**
 * Runs several repository calls as one database transaction: all their changes are saved together
 * or, if anything fails, none of them (NFR-07, FR-86).
 *
 * <p>Services use this interface instead of opening Hibernate transactions themselves, so they do
 * not depend on Hibernate and can be tested with a simple fake.
 */
public interface UnitOfWork {

    /**
     * Runs work in one transaction. If a transaction is already open on the calling thread, the work
     * joins it; otherwise a new one is committed when the work returns and rolled back if it throws.
     *
     * @param work the repository calls to make
     * @param <T> the result type
     * @return what {@code work} returns
     */
    <T> T inTransaction(Supplier<T> work);
}
