package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.repository.AssistanceRequestRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link AssistanceRequestRepository}.
 */
public class HibernateAssistanceRequestRepository extends HibernateRepository<AssistanceRequest, Integer>
        implements AssistanceRequestRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateAssistanceRequestRepository(SessionFactory sessionFactory) {
        super(sessionFactory, AssistanceRequest.class);
    }

    @Override
    public List<AssistanceRequest> findOpen() {
        return list("from AssistanceRequest r where r.status <> com.fleetops.domain.enums.IncidentStatus.RESOLVED "
                + "order by r.createdAt asc, r.requestId asc");
    }

    @Override
    public List<AssistanceRequest> findByVessel(int vesselId) {
        return list("from AssistanceRequest r where r.vessel.vesselId = :vesselId "
                + "order by r.createdAt desc, r.requestId desc", "vesselId", vesselId);
    }
}
