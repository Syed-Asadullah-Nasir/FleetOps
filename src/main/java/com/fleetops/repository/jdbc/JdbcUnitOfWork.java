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

/** JDBC implementation of UnitOfWork (NFR-07, NFR-23). */
public class JdbcUnitOfWork implements UnitOfWork {

    private static final Logger LOGGER = Logger.getLogger(JdbcUnitOfWork.class.getName());
    private static final String PROBLEM = "The changes could not be saved because of a database problem.";

    private static final ThreadLocal<List<Runnable>> PENDING = new ThreadLocal<>();

    private final DatabaseManager db;

    /** Creates the unit of work. */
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

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "An action after a commit failed", e);
        }
    }
}
