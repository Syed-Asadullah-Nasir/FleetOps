package com.fleetops.ui.map;

import com.fleetops.service.fleet.MapSnapshot;

/** Where a LiveMapPanel gets what it draws. */
@FunctionalInterface
public interface MapDataSource {

    /** Loads what the map shows now. */
    MapSnapshot load();
}
