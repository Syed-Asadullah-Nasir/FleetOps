package com.fleetops.repository;

import com.fleetops.domain.model.Alert;
import java.util.List;

/** Storage of alerts (FR-38 to FR-44, FR-81). */
public interface AlertRepository extends Repository<Alert, Integer> {

    /** Returns the alerts that are not resolved yet, that is, OPEN or ACKNOWLEDGED (FR-41, FR-44). */
    List<Alert> findOpen();

    /** Returns all alerts about a vessel, including resolved ones. */
    List<Alert> findByVessel(int vesselId);
}
