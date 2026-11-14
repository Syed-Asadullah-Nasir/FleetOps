package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.repository.PortRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link PortRepository}.
 */
public class HibernatePortRepository extends HibernateRepository<Port, Integer> implements PortRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernatePortRepository(SessionFactory sessionFactory) {
        super(sessionFactory, Port.class);
    }

    @Override
    public Port findByName(String name) {
        return first("from Port p where p.name = :name", "name", name);
    }

    @Override
    public NavigableArea getNavigableArea() {
        return inTransaction(session -> {
            List<NavigableArea> areas = session
                    .createQuery("from NavigableArea a order by a.areaId", NavigableArea.class)
                    .setMaxResults(1)
                    .getResultList();
            return areas.isEmpty() ? null : areas.get(0);
        });
    }

    @Override
    public NavigableArea saveNavigableArea(NavigableArea area) {
        return inTransaction(session -> {
            if (area.getAreaId() == 0) {
                session.persist(area);
                return area;
            }
            NavigableArea merged = session.merge(area);
            session.flush();
            return merged;
        });
    }
}
