package com.fleetops.service.admin;

import com.fleetops.domain.enums.IncidentStatus;
import com.fleetops.domain.model.Incident;
import com.fleetops.repository.IncidentRepository;
import java.util.List;

/** An in-memory {@link IncidentRepository} for service tests. */
class FakeIncidentRepository extends ListRepository<Incident> implements IncidentRepository {

    FakeIncidentRepository() {
        super(Incident::getIncidentId, Incident::setIncidentId);
    }

    @Override
    public List<Incident> findOpen() {
        return items.stream().filter(i -> i.getStatus() != IncidentStatus.RESOLVED).toList();
    }

    @Override
    public List<Incident> findByVessel(int vesselId) {
        return items.stream().filter(i -> i.getVessel().getVesselId() == vesselId).toList();
    }
}
