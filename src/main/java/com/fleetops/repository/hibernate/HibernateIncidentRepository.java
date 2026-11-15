package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.Incident;
import com.fleetops.repository.IncidentRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link IncidentRepository}.
 */
public class HibernateIncidentRepository extends HibernateRepository<Incident, Integer>
        implements IncidentRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateIncidentRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Incident.class);
    }

    @Override
    public List<Incident> findOpen() {
        return list("from Incident i where i.status <> com.fleetops.domain.enums.IncidentStatus.RESOLVED "
                + "order by i.reportedAt desc, i.incidentId desc");
    }

    @Override
    public List<Incident> findByVessel(int vesselId) {
        return list("from Incident i where i.vessel.vesselId = :vesselId order by i.reportedAt desc, i.incidentId desc",
                "vesselId", vesselId);
    }
}
