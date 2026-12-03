package com.fleetops.repository;

import com.fleetops.domain.model.Vessel;

/** Storage of vessels (FR-07 to FR-11). */
public interface VesselRepository extends Repository<Vessel, Integer> {

    /** Finds a vessel by its ID from the fleet file or the Administrator, for example MV-1 (FR-07, FR-86). */
    Vessel findByCode(String code);

    /** Finds the vessel that a vessel operator is linked to (FR-05). */
    Vessel findByOperator(int userId);
}
