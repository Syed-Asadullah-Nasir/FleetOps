package com.fleetops.repository;

import com.fleetops.domain.model.Vessel;

/**
 * Storage of vessels (FR-07 to FR-11).
 */
public interface VesselRepository extends Repository<Vessel, Integer> {

    /**
     * Finds the vessel that a vessel operator is linked to (FR-05).
     *
     * @param userId the id of the vessel operator
     * @return the vessel, or {@code null} if the user is not linked to a vessel
     */
    Vessel findByOperator(int userId);
}
