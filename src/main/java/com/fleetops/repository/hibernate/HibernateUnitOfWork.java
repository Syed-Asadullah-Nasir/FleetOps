package com.fleetops.repository.hibernate;

import com.fleetops.repository.UnitOfWork;
import java.util.Objects;
import java.util.function.Supplier;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

/**
 * Hibernate implementation of {@link UnitOfWork}. It opens the transaction on the session of the
 * current thread, which the Hibernate repositories join, so every repository call inside the work
 * belongs to the same transaction.
 */
public class HibernateUnitOfWork implements UnitOfWork {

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
        try {
            T result = work.get();
            transaction.commit();
            return result;
        } catch (RuntimeException e) {
            if (transaction.isActive()) {
                try {
                    transaction.rollback();
                } catch (RuntimeException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
            }
            throw e;
        }
    }
}
