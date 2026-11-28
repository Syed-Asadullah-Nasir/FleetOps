package com.fleetops.repository.hibernate;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.repository.AuditLogRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link AuditLogRepository}.
 */
public class HibernateAuditLogRepository extends HibernateRepository<AuditLog, Integer>
        implements AuditLogRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateAuditLogRepository(SessionFactory sessionFactory) {
        super(sessionFactory, AuditLog.class);
    }

    @Override
    public List<AuditLog> findByEntity(AuditEntityType type, int id) {
        return list("from AuditLog l where l.entityType = :type and l.entityId = :id "
                + "order by l.loggedAt asc, l.auditId asc", "type", type, "id", id);
    }

    @Override
    public List<AuditLog> findRecent(AuditEntityType type, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        return inTransaction(session -> {
            String filter = type == null ? "" : "where l.entityType = :type ";
            org.hibernate.query.Query<AuditLog> query = session.createQuery("select l from AuditLog l join fetch l.user "
                    + filter + "order by l.loggedAt desc, l.auditId desc", AuditLog.class);
            if (type != null) {
                query.setParameter("type", type);
            }
            return query.setMaxResults(limit).getResultList();
        });
    }
}
