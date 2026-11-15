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

    /**
     * Runs an action once the current transaction has been committed, for example to publish an event
     * only for changes that were really saved. If the transaction is rolled back the action is dropped.
     * When called inside an inner unit of work that joined an outer one, the action waits for the commit
     * of the outer one. Outside any unit of work the action runs at once.
     *
     * @param action what to do after the commit
     */
    void afterCommit(Runnable action);
}
