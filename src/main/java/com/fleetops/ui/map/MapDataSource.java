package com.fleetops.ui.map;

import com.fleetops.service.fleet.MapSnapshot;

/**
 * Where a {@link LiveMapPanel} gets what it draws. In the application it is
 * {@code context.map()::snapshot}, so the map only calls a service and never touches a repository or
 * Hibernate; tests pass a fake. The map calls it off the Swing thread (NFR-03).
 */
@FunctionalInterface
public interface MapDataSource {

    /**
     * Loads what the map shows now.
     *
     * @return the snapshot, never {@code null}
     * @throws com.fleetops.exception.FleetOpsException if the data cannot be loaded; the map keeps the
     *         previous picture and shows the plain message
     */
    MapSnapshot load();
}
