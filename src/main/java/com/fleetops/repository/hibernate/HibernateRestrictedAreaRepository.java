package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.repository.RestrictedAreaRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link RestrictedAreaRepository}.
 */
public class HibernateRestrictedAreaRepository extends HibernateRepository<RestrictedArea, Integer>
        implements RestrictedAreaRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateRestrictedAreaRepository(SessionFactory sessionFactory) {
        super(sessionFactory, RestrictedArea.class);
    }

    @Override
    public List<RestrictedArea> findActive() {
        return list("from RestrictedArea a where a.active = true order by a.areaId");
    }
}
