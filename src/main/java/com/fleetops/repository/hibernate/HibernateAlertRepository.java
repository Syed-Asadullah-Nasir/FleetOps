package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.Alert;
import com.fleetops.repository.AlertRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link AlertRepository}.
 */
public class HibernateAlertRepository extends HibernateRepository<Alert, Integer> implements AlertRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateAlertRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Alert.class);
    }

    @Override
    public List<Alert> findOpen() {
        return list("from Alert a where a.status <> com.fleetops.domain.enums.AlertStatus.RESOLVED "
                + "order by a.createdAt desc, a.alertId desc");
    }

    @Override
    public List<Alert> findByVessel(int vesselId) {
        return list("from Alert a where a.vessel.vesselId = :vesselId order by a.createdAt desc, a.alertId desc",
                "vesselId", vesselId);
    }
}
