package com.fleetops.repository;

import com.fleetops.domain.model.Vessel;

/**
 * Storage of vessels (FR-07 to FR-11).
 */
public interface VesselRepository extends Repository<Vessel, Integer> {

    /**
     * Finds a vessel by its ID from the fleet file or the Administrator, for example {@code MV-1}
     * (FR-07, FR-86).
     *
     * @param code the vessel ID
     * @return the vessel, or {@code null} if there is none with this ID
     */
    Vessel findByCode(String code);

    /**
     * Finds the vessel that a vessel operator is linked to (FR-05).
     *
     * @param userId the id of the vessel operator
     * @return the vessel, or {@code null} if the user is not linked to a vessel
     */
    Vessel findByOperator(int userId);
}
