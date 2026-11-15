package com.fleetops.service.voyage;

import com.fleetops.repository.UnitOfWork;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A unit of work without a database that behaves like the real one where it matters for services: inner
 * units join the outer one, after-commit actions run when the outermost unit returns normally and are
 * dropped when it throws. Counts the outermost transactions.
 */
final class FakeUnitOfWork implements UnitOfWork {

    private List<Runnable> pending;
    private int commits;
    private int rollbacks;

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        if (pending != null) {
            return work.get();
        }
        pending = new ArrayList<>();
        List<Runnable> committed;
        T result;
        try {
            result = work.get();
            committed = pending;
            commits++;
        } catch (RuntimeException e) {
            rollbacks++;
            throw e;
        } finally {
            pending = null;
        }
        committed.forEach(Runnable::run);
        return result;
    }

    @Override
    public void afterCommit(Runnable action) {
        if (pending == null) {
            action.run();
        } else {
            pending.add(action);
        }
    }

    /** How many outermost transactions committed. */
    int commits() {
        return commits;
    }

    /** How many outermost transactions were rolled back. */
    int rollbacks() {
        return rollbacks;
    }
}
