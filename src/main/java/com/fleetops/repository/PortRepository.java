package com.fleetops.repository;

import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;

/**
 * Storage of ports and of the navigable water (FR-12 to FR-16).
 */
public interface PortRepository extends Repository<Port, Integer> {

    /**
     * Finds a port by its ID from the fleet file or the Administrator, for example {@code KWT-1}
     * (FR-86).
     *
     * @param code the port ID
     * @return the port, or {@code null} if there is none with this ID
     */
    Port findByCode(String code);

    /**
     * Finds a port by its name.
     *
     * @param name the port name
     * @return the port, or {@code null} if there is none with this name
     */
    Port findByName(String name);

    /**
     * Returns the navigable water. There is only one.
     *
     * @return the navigable area, or {@code null} if none has been imported yet
     */
    NavigableArea getNavigableArea();

    /**
     * Saves the navigable water: a new area (id 0) is inserted, a saved one is updated. The
     * catalog does not list this method, but {@code PortService.updateNavigableArea} and the
     * data import (FR-12) need a way to store the area.
     *
     * @param area the navigable area
     * @return the saved area
     * @throws com.fleetops.exception.ConcurrentUpdateException if someone else changed the area meanwhile
     */
    NavigableArea saveNavigableArea(NavigableArea area);
}
