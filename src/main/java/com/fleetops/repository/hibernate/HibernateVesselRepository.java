package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.Vessel;
import com.fleetops.repository.VesselRepository;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link VesselRepository}.
 */
public class HibernateVesselRepository extends HibernateRepository<Vessel, Integer> implements VesselRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateVesselRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Vessel.class);
    }

    @Override
    public Vessel findByCode(String code) {
        return first("from Vessel v where v.code = :code", "code", code);
    }

    @Override
    public Vessel findByOperator(int userId) {
        return first("from Vessel v where v.operator.userId = :userId", "userId", userId);
    }
}
