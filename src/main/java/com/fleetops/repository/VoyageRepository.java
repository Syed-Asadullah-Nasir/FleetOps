package com.fleetops.repository;

import com.fleetops.domain.model.Voyage;
import java.util.List;

/** Storage of voyages with their route and history (FR-23 to FR-32). */
public interface VoyageRepository extends Repository<Voyage, Integer> {

    /** Returns all voyages of a vessel, oldest first. */
    List<Voyage> findByVessel(int vesselId);

    /** Returns the voyages that are not finished, that is, neither COMPLETED nor CANCELLED (FR-21, FR-24, FR-76). */
    List<Voyage> findActive();
}
