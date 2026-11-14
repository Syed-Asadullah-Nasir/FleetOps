package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.Voyage;
import com.fleetops.repository.VoyageRepository;
import java.util.List;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link VoyageRepository}. The route is always loaded; this class
 * also loads the history, so callers can read both after the session has ended.
 */
public class HibernateVoyageRepository extends HibernateRepository<Voyage, Integer> implements VoyageRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateVoyageRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Voyage.class);
    }

    @Override
    protected void initialize(Voyage voyage) {
        Hibernate.initialize(voyage.getRoute());
        Hibernate.initialize(voyage.getHistory());
    }

    @Override
    public List<Voyage> findByVessel(int vesselId) {
        return list("from Voyage v where v.vessel.vesselId = :vesselId order by v.voyageId", "vesselId", vesselId);
    }

    @Override
    public List<Voyage> findActive() {
        return list("from Voyage v where v.status not in "
                + "(com.fleetops.domain.enums.VoyageStatus.COMPLETED, com.fleetops.domain.enums.VoyageStatus.CANCELLED) "
                + "order by v.voyageId");
    }
}
