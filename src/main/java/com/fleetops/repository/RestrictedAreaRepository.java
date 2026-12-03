package com.fleetops.repository;

import com.fleetops.domain.model.RestrictedArea;
import java.util.List;

/** Storage of restricted areas (FR-17 to FR-22). */
public interface RestrictedAreaRepository extends Repository<RestrictedArea, Integer> {

    /** Returns the active restricted areas (FR-19). */
    List<RestrictedArea> findActive();
}
