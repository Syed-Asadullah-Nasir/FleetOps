package com.fleetops.service.admin;

import com.fleetops.domain.enums.AlertStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.repository.AlertRepository;
import java.util.List;

/** An in-memory {@link AlertRepository} for service tests. */
class FakeAlertRepository extends ListRepository<Alert> implements AlertRepository {

    FakeAlertRepository() {
        super(Alert::getAlertId, Alert::setAlertId);
    }

    @Override
    public List<Alert> findOpen() {
        return items.stream().filter(a -> a.getStatus() != AlertStatus.RESOLVED).toList();
    }

    @Override
    public List<Alert> findByVessel(int vesselId) {
        return items.stream().filter(a -> a.getVessel().getVesselId() == vesselId).toList();
    }
}
