package com.fleetops.service.admin;

import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Voyage;
import com.fleetops.repository.VoyageRepository;
import java.util.List;

/** An in-memory {@link VoyageRepository} for service tests. */
class FakeVoyageRepository extends ListRepository<Voyage> implements VoyageRepository {

    FakeVoyageRepository() {
        super(Voyage::getVoyageId, Voyage::setVoyageId);
    }

    @Override
    public List<Voyage> findByVessel(int vesselId) {
        return items.stream().filter(v -> v.getVessel().getVesselId() == vesselId).toList();
    }

    @Override
    public List<Voyage> findActive() {
        return items.stream().filter(v -> v.getStatus() == VoyageStatus.IN_TRANSIT).toList();
    }
}
