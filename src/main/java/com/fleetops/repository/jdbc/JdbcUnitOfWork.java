package com.fleetops.repository.jdbc;

import com.fleetops.exception.FleetOpsException;
import com.fleetops.repository.UnitOfWork;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * JDBC implementation of {@link UnitOfWork} (NFR-07, NFR-23). It opens the transaction of
 * {@link DatabaseManager}, which every JDBC repository on the same thread joins, so several JDBC
 * repository calls are committed together or rolled back together.
 *
 * <p>{@code HibernateUnitOfWork} only covers Hibernate repositories; the JDBC repositories for reports and
 * settings need this class for the same guarantee. If a transaction is already open on the thread, the work
 * joins it. Actions given to {@link #afterCommit(Runnable)} run after the outermost commit and are dropped
 * on a rollback.
 */
public class JdbcUnitOfWork implements UnitOfWork {

    private static final Logger LOGGER = Logger.getLogger(JdbcUnitOfWork.class.getName());
    private static final String PROBLEM = "The changes could not be saved because of a database problem.";

    /** Actions waiting for the commit of the outermost unit of work on this thread; null outside one. */
    private static final ThreadLocal<List<Runnable>> PENDING = new ThreadLocal<>();

    private final DatabaseManager db;

    /**
     * Creates the unit of work.
     *
     * @param db the manager the JDBC repositories use
     */
    public JdbcUnitOfWork(DatabaseManager db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        if (db.isInTransaction()) {
            return work.get();
        }
        try {
            db.begin();
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Could not start a transaction", e);
            throw new FleetOpsException(PROBLEM, e);
        }
        PENDING.set(new ArrayList<>());
        List<Runnable> committed;
        T result;
        try {
            result = work.get();
            db.commit();
            committed = PENDING.get();
        } catch (RuntimeException e) {
            rollback(e);
            throw e;
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Could not commit the transaction", e);
            throw new FleetOpsException(PROBLEM, e);
        } finally {
            PENDING.remove();
        }
        committed.forEach(JdbcUnitOfWork::runSafely);
        return result;
    }

    @Override
    public void afterCommit(Runnable action) {
        Objects.requireNonNull(action, "action");
        List<Runnable> pending = PENDING.get();
        if (pending == null) {
            runSafely(action);
        } else {
            pending.add(action);
        }
    }

    private void rollback(RuntimeException cause) {
        try {
            db.rollback();
        } catch (SQLException rollbackError) {
            cause.addSuppressed(rollbackError);
        }
    }

    /** The data is already saved, so a failing action is logged and the others still run. */
    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "An action after a commit failed", e);
        }
    }
}
