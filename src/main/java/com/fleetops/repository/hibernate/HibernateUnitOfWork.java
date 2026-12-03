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

/** Hibernate implementation of UnitOfWork. */
public class HibernateUnitOfWork implements UnitOfWork {

    private static final Logger LOGGER = Logger.getLogger(HibernateUnitOfWork.class.getName());

    private static final ThreadLocal<List<Runnable>> PENDING = new ThreadLocal<>();

    private final SessionFactory sessionFactory;

    /** Creates the unit of work. */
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

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "An action after a commit failed", e);
        }
    }
}
