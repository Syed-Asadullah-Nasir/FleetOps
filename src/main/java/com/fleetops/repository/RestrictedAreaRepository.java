package com.fleetops.repository;

import com.fleetops.domain.model.RestrictedArea;
import java.util.List;

/**
 * Storage of restricted areas (FR-17 to FR-22).
 */
public interface RestrictedAreaRepository extends Repository<RestrictedArea, Integer> {

    /**
     * Returns the active restricted areas, which are the only ones used in route calculation
     * and conflict checks (FR-19).
     *
     * @return the active areas ordered by id, possibly empty
     */
    List<RestrictedArea> findActive();
}
