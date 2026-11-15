package com.fleetops.repository.hibernate;

import com.fleetops.repository.UnitOfWork;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

/**
 * Hibernate implementation of {@link UnitOfWork}. It opens the transaction on the session of the
 * current thread, which the Hibernate repositories join, so every repository call inside the work
 * belongs to the same transaction.
 *
 * <p>Actions registered with {@link #afterCommit(Runnable)} are kept per thread and run after the
 * outermost unit of work on that thread has committed, in the order they were registered. They run after
 * the transaction and the session are finished, so they may start new units of work themselves.
 */
public class HibernateUnitOfWork implements UnitOfWork {

    private static final Logger LOGGER = Logger.getLogger(HibernateUnitOfWork.class.getName());

    /** Actions waiting for the commit of the outermost unit of work on this thread; null outside one. */
    private static final ThreadLocal<List<Runnable>> PENDING = new ThreadLocal<>();

    private final SessionFactory sessionFactory;

    /**
     * Creates the unit of work.
     *
     * @param sessionFactory the session factory the repositories use
     */
    public HibernateUnitOfWork(SessionFactory sessionFactory) {
        this.sessionFactory = Objects.requireNonNull(sessionFactory, "sessionFactory");
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        Session session = sessionFactory.getCurrentSession();
        if (session.getTransaction().isActive()) {
            return work.get();
        }
        Transaction transaction = session.beginTransaction();
        PENDING.set(new ArrayList<>());
        List<Runnable> committed;
        T result;
        try {
            result = work.get();
            transaction.commit();
            committed = PENDING.get();
        } catch (RuntimeException e) {
            if (transaction.isActive()) {
                try {
                    transaction.rollback();
                } catch (RuntimeException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
            }
            throw e;
        } finally {
            PENDING.remove();
        }
        committed.forEach(HibernateUnitOfWork::runSafely);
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

    /** The data is already saved, so a failing action is logged and the others still run. */
    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "An action after a commit failed", e);
        }
    }
}
