package com.fleetops.service.fleet;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import java.util.List;

/** The contents of a fleet JSON file after reading, before anything is saved (FR-11, FR-12). */
public record FleetFile(String scenarioName, List<GeoPoint> water, List<PortRecord> ports, List<VesselRecord> vessels) {

    /** Creates the contents; the lists are copied. */
    public FleetFile {
        water = water == null ? null : List.copyOf(water);
        ports = List.copyOf(ports);
        vessels = List.copyOf(vessels);
    }

    /** One port from the file. */
    public record PortRecord(String code, String name, GeoPoint position) {
    }

    /** One vessel from the file. */
    public record VesselRecord(String code, String name, String cargoType, double speedKnots, double heading,
            double fuelT, VesselStatus status, GeoPoint position) {
    }
}
