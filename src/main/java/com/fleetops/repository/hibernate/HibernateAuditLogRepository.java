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
}
