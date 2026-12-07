package com.fleetops.repository;

import com.fleetops.domain.model.Incident;
import java.util.List;

/** Storage of incidents (FR-45 to FR-48). */
public interface IncidentRepository extends Repository<Incident, Integer> {

    /** Returns the incidents that are not resolved yet, that is, OPEN, ACKNOWLEDGED or IN_PROGRESS. */
    List<Incident> findOpen();

    /** Returns all incidents of a vessel, including resolved ones (FR-51). */
    List<Incident> findByVessel(int vesselId);
}
