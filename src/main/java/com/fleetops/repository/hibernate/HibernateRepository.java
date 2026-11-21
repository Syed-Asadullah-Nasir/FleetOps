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

/**
 * Hibernate implementation of the basic repository operations (NFR-23).
 *
 * <p>Every method runs in a transaction. If a transaction is already open on the calling thread,
 * the method joins it and leaves commit or rollback to whoever opened it; this lets several
 * repository calls be saved together or not at all (NFR-07). Otherwise the method opens its own
 * transaction, commits on success and rolls back on error.
 *
 * <p>If a saved object was changed by someone else since it was loaded, {@link #save(Object)} throws a
 * {@link ConcurrentUpdateException} instead of overwriting the change (optimistic locking, FR-83).
 *
 * <p>Objects are returned detached: they can be read after the method returns, but lazy
 * relations that were not loaded cannot. Subclasses override {@link #initialize(Object)} to load
 * what callers need.
 *
 * @param <T> the entity type
 * @param <ID> the type of its id
 */
public abstract class HibernateRepository<T, ID extends Serializable> implements Repository<T, ID> {

    /** The factory that opens Hibernate sessions. */
    protected final SessionFactory sessionFactory;

    private final Class<T> entityClass;

    /**
     * Creates a repository for one entity type.
     *
     * @param sessionFactory the session factory, for example from {@link HibernateUtil#getSessionFactory()}
     * @param entityClass the entity type
     */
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
                // Written now, in the order of the calls: Hibernate would otherwise write inserts before deletes at
                // the end of the transaction, so a record could not take the unique name of one deleted before it
                // (for example a merged restricted area). A rollback still undoes it.
                session.flush();
            }
            return null;
        });
    }

    /**
     * Loads everything a caller needs from a found object while its session is still open.
     * The default does nothing.
     *
     * @param entity an object that was just loaded
     */
    protected void initialize(T entity) {
        // nothing to load by default
    }

    /**
     * Runs a query and loads the lazy parts of every result. For use by subclasses.
     *
     * @param hql the HQL text
     * @param parameters pairs of parameter name and value
     * @return the results
     */
    protected List<T> list(String hql, Object... parameters) {
        return inTransaction(session -> {
            List<T> result = query(session, hql, parameters).getResultList();
            result.forEach(this::initialize);
            return result;
        });
    }

    /**
     * Runs a query that returns at most one result.
     *
     * @param hql the HQL text
     * @param parameters pairs of parameter name and value
     * @return the first result, or {@code null} if there is none
     */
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

    /**
     * Runs work in a transaction on the session of the current thread: joins the open
     * transaction if there is one, otherwise opens one and ends it.
     *
     * @param work the work to do
     * @param <R> the result type
     * @return what {@code work} returns
     */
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
