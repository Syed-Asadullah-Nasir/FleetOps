package com.fleetops.service.fleet;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import java.util.List;

/**
 * The contents of a fleet JSON file after reading, before anything is saved (FR-11, FR-12).
 *
 * @param scenarioName the scenario name from the file, or {@code null} if it has none
 * @param water the navigable-water points exactly as listed in the file, normally closed
 *        (the last point repeats the first), or {@code null} if the list could not be read
 * @param ports the ports in file order
 * @param vessels the vessels in file order
 */
public record FleetFile(String scenarioName, List<GeoPoint> water, List<PortRecord> ports, List<VesselRecord> vessels) {

    /**
     * Creates the contents; the lists are copied.
     *
     * @param scenarioName the scenario name, or {@code null}
     * @param water the navigable-water points, or {@code null}
     * @param ports the ports
     * @param vessels the vessels
     */
    public FleetFile {
        water = water == null ? null : List.copyOf(water);
        ports = List.copyOf(ports);
        vessels = List.copyOf(vessels);
    }

    /**
     * One port from the file.
     *
     * @param code the port ID, for example {@code KWT-1}
     * @param name the port name
     * @param position the position as [lat, lng]
     */
    public record PortRecord(String code, String name, GeoPoint position) {
    }

    /**
     * One vessel from the file. The file has no tank capacity and no burn rate, and its destination
     * is not imported, because a vessel's destination comes from its voyage (FR-07).
     *
     * @param code the vessel ID, for example {@code MV-1}
     * @param name the vessel name
     * @param cargoType the cargo
     * @param speedKnots the speed in knots
     * @param heading the heading in degrees from true north
     * @param fuelT the fuel on board in tons
     * @param status the status the file asks for
     * @param position the position as [lat, lng]
     */
    public record VesselRecord(String code, String name, String cargoType, double speedKnots, double heading,
            double fuelT, VesselStatus status, GeoPoint position) {
    }
}
