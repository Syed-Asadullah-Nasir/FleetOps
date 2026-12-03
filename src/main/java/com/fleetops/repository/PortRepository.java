package com.fleetops.repository;

import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;

/** Storage of ports and of the navigable water (FR-12 to FR-16). */
public interface PortRepository extends Repository<Port, Integer> {

    /** Finds a port by its ID from the fleet file or the Administrator, for example KWT-1 (FR-86). */
    Port findByCode(String code);

    /** Finds a port by its name. */
    Port findByName(String name);

    /** Returns the navigable water. */
    NavigableArea getNavigableArea();

    /** Saves the navigable water: a new area (id 0) is inserted, a saved one is updated. */
    NavigableArea saveNavigableArea(NavigableArea area);
}
