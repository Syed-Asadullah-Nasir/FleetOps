package com.fleetops.repository;

import com.fleetops.domain.model.Voyage;
import java.util.List;

/**
 * Storage of voyages with their route and history (FR-23 to FR-32).
 *
 * <p>Voyages are returned with their route waypoints and history loaded.
 */
public interface VoyageRepository extends Repository<Voyage, Integer> {

    /**
     * Returns all voyages of a vessel, oldest first.
     *
     * @param vesselId the vessel id
     * @return the voyages ordered by id, possibly empty
     */
    List<Voyage> findByVessel(int vesselId);

    /**
     * Returns the voyages that are not finished, that is, neither COMPLETED nor CANCELLED
     * (FR-21, FR-24, FR-76).
     *
     * @return the unfinished voyages ordered by id, possibly empty
     */
    List<Voyage> findActive();
}
