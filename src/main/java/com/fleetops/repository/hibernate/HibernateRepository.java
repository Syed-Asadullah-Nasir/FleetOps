package com.fleetops.repository.hibernate;

import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.repository.Repository;
import jakarta.persistence.OptimisticLockException;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.StaleStateException;
import org.hibernate.Transaction;

/** Hibernate implementation of the basic repository operations (NFR-23). */
public abstract class HibernateRepository<T, ID extends Serializable> implements Repository<T, ID> {

    protected final SessionFactory sessionFactory;

    private final Class<T> entityClass;

    /** Creates a repository for one entity type. */
    protected HibernateRepository(SessionFactory sessionFactory, Class<T> entityClass) {
        this.sessionFactory = Objects.requireNonNull(sessionFactory, "sessionFactory");
        this.entityClass = Objects.requireNonNull(entityClass, "entityClass");
    }

    @Override
    public Optional<T> findById(ID id) {
        Objects.requireNonNull(id, "id");
        return inTransaction(session -> {
            T entity = session.find(entityClass, id);
            if (entity != null) {
                initialize(entity);
            }
            return Optional.ofNullable(entity);
        });
    }

    @Override
    public List<T> findAll() {
        return inTransaction(session -> {
            List<T> all = session.createQuery("from " + entityClass.getSimpleName(), entityClass).getResultList();
            all.forEach(this::initialize);
            return all;
        });
    }

    @Override
    public T save(T entity) {
        Objects.requireNonNull(entity, "entity");
        return inTransaction(session -> {
            try {
                if (isNew(entity)) {
                    session.persist(entity);
                    return entity;
                }
                T merged = session.merge(entity);
                session.flush();
                return merged;
            } catch (OptimisticLockException | StaleStateException e) {
                // Someone else saved the same record first (FR-83).
                throw new ConcurrentUpdateException(entityClass.getSimpleName(), e);
            }
        });
    }

    @Override
    public void delete(ID id) {
        Objects.requireNonNull(id, "id");
        inTransaction(session -> {
            T entity = session.find(entityClass, id);
            if (entity != null) {
                session.remove(entity);
                // Flush now so a delete runs before an insert that reuses its unique name.
                session.flush();
            }
            return null;
        });
    }

    /** Loads everything a caller needs from a found object while its session is still open. */
    protected void initialize(T entity) {}

    /** Runs a query and loads the lazy parts of every result. */
    protected List<T> list(String hql, Object... parameters) {
        return inTransaction(session -> {
            List<T> result = query(session, hql, parameters).getResultList();
            result.forEach(this::initialize);
            return result;
        });
    }

    /** Runs a query that returns at most one result. */
    protected T first(String hql, Object... parameters) {
        return inTransaction(session -> {
            List<T> result = query(session, hql, parameters).setMaxResults(1).getResultList();
            if (result.isEmpty()) {
                return null;
            }
            initialize(result.get(0));
            return result.get(0);
        });
    }

    private org.hibernate.query.Query<T> query(Session session, String hql, Object[] parameters) {
        org.hibernate.query.Query<T> query = session.createQuery(hql, entityClass);
        for (int i = 0; i + 1 < parameters.length; i += 2) {
            query.setParameter((String) parameters[i], parameters[i + 1]);
        }
        return query;
    }

    /** Runs work in the open transaction, or in a new one if none is open. */
    protected <R> R inTransaction(Function<Session, R> work) {
        Session session = sessionFactory.getCurrentSession();
        Transaction transaction = session.getTransaction();
        if (transaction.isActive()) {
            return work.apply(session);
        }
        transaction = session.beginTransaction();
        try {
            R result = work.apply(session);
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

    private boolean isNew(T entity) {
        Object id = sessionFactory.getPersistenceUnitUtil().getIdentifier(entity);
        return id == null || (id instanceof Number number && number.longValue() == 0L);
    }
}
