package com.fleetops.service.fleet;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.GeoPoint;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Everything the live map shows at one moment (FR-53), as immutable values made by {@link MapService}.
 * The map screen only draws these values; it never sees an entity, a repository or Hibernate. Two
 * snapshots with the same content are equal, so the map can find out what changed.
 *
 * @param water the corners of the navigable water, empty if none has been imported yet
 * @param ports the active ports
 * @param vessels the vessels the current user may see (FR-60), with their colour state (FR-54)
 * @param routes the routes of the active voyages of those vessels
 * @param zones the active restricted areas (FR-22)
 * @param inactiveZones the inactive restricted areas; only an Administrator gets them, so they can be
 *        edited and reactivated on the map. Empty for every other role. They are never used for routing.
 */
public record MapSnapshot(List<GeoPoint> water, List<PortMark> ports, List<VesselMark> vessels,
        List<RouteLine> routes, List<ZoneShape> zones, List<ZoneShape> inactiveZones) {

    /**
     * Copies every list, so the snapshot cannot change afterwards.
     *
     * @throws NullPointerException if a list or one of its elements is {@code null}
     */
    public MapSnapshot {
        water = List.copyOf(water);
        ports = List.copyOf(ports);
        vessels = List.copyOf(vessels);
        routes = List.copyOf(routes);
        zones = List.copyOf(zones);
        inactiveZones = List.copyOf(inactiveZones);
    }

    /**
     * Creates a snapshot without inactive areas, as every role except the Administrator gets it.
     *
     * @param water the corners of the navigable water
     * @param ports the active ports
     * @param vessels the visible vessels
     * @param routes the routes of their active voyages
     * @param zones the active restricted areas
     */
    public MapSnapshot(List<GeoPoint> water, List<PortMark> ports, List<VesselMark> vessels, List<RouteLine> routes,
            List<ZoneShape> zones) {
        this(water, ports, vessels, routes, zones, List.of());
    }

    /**
     * Returns a snapshot with nothing in it, for example before the first load.
     *
     * @return the empty snapshot
     */
    public static MapSnapshot empty() {
        return new MapSnapshot(List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /**
     * Finds a vessel of this snapshot.
     *
     * @param vesselId the id of the vessel
     * @return the vessel, or {@code null} if it is not in the snapshot
     */
    public VesselMark vessel(int vesselId) {
        return vessels.stream().filter(v -> v.vesselId() == vesselId).findFirst().orElse(null);
    }

    /**
     * Finds the route of a vessel's active voyage.
     *
     * @param vesselId the id of the vessel
     * @return the route, or {@code null} if the vessel has no routed active voyage
     */
    public RouteLine routeOf(int vesselId) {
        return routes.stream().filter(r -> r.vesselId() == vesselId).findFirst().orElse(null);
    }

    /**
     * The colour state of a vessel on the map (FR-54): what the Dispatcher must do. {@link MarkerRules}
     * decides it: help requested, then inside an active restricted area (FR-67 takes precedence over the
     * marker colours), then low fuel, then sheltering at a port, then route blocked, then normal.
     */
    public enum VesselState {
        /** No conflict, fuel enough, no open help request; also a vessel that has arrived at its destination. */
        NORMAL("Normal"),
        /** An open low-fuel alert, a failed fuel check, or no fuel on board, outside every active area. */
        LOW_FUEL("Low fuel"),
        /** Inside an active restricted area, without a route, or with an open route or zone alert. */
        ROUTE_BLOCKED("Route blocked"),
        /** An open help request that is not resolved yet. */
        HELP_REQUESTED("Help requested"),
        /**
         * At a port outside every active area that is not its destination, with a voyage that waits (no route,
         * held or diverted): safe for now, still has to travel.
         */
        SHELTERING("At port, waiting for a route");

        private final String label;

        VesselState(String label) {
            this.label = label;
        }

        /**
         * Returns the words used on the map, in the legend and in the tables, for example "Route blocked".
         *
         * @return the words used on the map, in the legend and in the tables, for example "Route blocked"
         */
        public String label() {
            return label;
        }
    }

    /**
     * A port on the map.
     *
     * @param portId the database id
     * @param code the ID from the fleet file, for example {@code KWT-1}
     * @param name the port name
     * @param location where the port is
     */
    public record PortMark(int portId, String code, String name, GeoPoint location) {
        /**
         * Checks the port mark.
         *
         * @throws NullPointerException if the name or location is {@code null}
         */
        public PortMark {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(location, "location");
        }
    }

    /**
     * An open or acknowledged alert of a vessel, shown as a badge on the map (FR-43, FR-53).
     *
     * @param type the alert type
     * @param severity the alert severity
     * @param message the alert text
     */
    public record AlertMark(AlertType type, AlertSeverity severity, String message) {
        /**
         * Checks the alert mark.
         *
         * @throws NullPointerException if the type or severity is {@code null}
         */
        public AlertMark {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(severity, "severity");
        }
    }

    /**
     * A vessel on the map with the details shown when it is selected (FR-55).
     *
     * @param vesselId the database id
     * @param code the ID from the fleet file, for example {@code MV-1}
     * @param name the vessel name
     * @param position the current position
     * @param speedKnots the speed in knots
     * @param heading the heading in degrees, 0 = north, clockwise
     * @param fuelT the fuel on board in tons
     * @param status the vessel status
     * @param state the colour state (FR-54)
     * @param destinationPortId the destination port of the active voyage, or {@code null} without one
     * @param destination the name of that port, or {@code null} without an active voyage
     * @param voyageStatus the status of the active voyage, or {@code null} without one
     * @param alerts the open and acknowledged alerts of the vessel, most severe first
     * @param atPort the port the vessel is at (within the position tolerance), or {@code null} at sea; the
     *        anchor badge is drawn when it is set
     * @param lowFuel whether the vessel is low on fuel, so the droplet badge is drawn, inside or outside a zone
     * @param atPortZone the name of the active restricted area the port lies in, or {@code null}
     * @param positionUpdatedAt when the position last changed, or {@code null} if it never did since the vessel
     *        was added; for a docked vessel this is when it arrived, and orders the vessels at a port
     */
    public record VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots,
            double heading, double fuelT, VesselStatus status, VesselState state, Integer destinationPortId,
            String destination, VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort, boolean lowFuel,
            String atPortZone, LocalDateTime positionUpdatedAt) {
        /**
         * Checks the vessel mark and copies its alert list.
         *
         * @throws NullPointerException if the name, position, status, state or alerts are {@code null}
         */
        public VesselMark {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(state, "state");
            alerts = List.copyOf(alerts);
        }

        /**
         * A vessel at sea, not at a port; see the canonical constructor for the parameters.
         *
         * @param vesselId the database id
         * @param code the ID from the fleet file
         * @param name the vessel name
         * @param position the current position
         * @param speedKnots the speed in knots
         * @param heading the heading in degrees
         * @param fuelT the fuel on board in tons
         * @param status the vessel status
         * @param state the colour state
         * @param destinationPortId the destination port id, or {@code null}
         * @param destination the destination name, or {@code null}
         * @param voyageStatus the voyage status, or {@code null}
         * @param alerts the active alerts, most severe first
         */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, null);
        }

        /**
         * A vessel at a port outside every zone, low on fuel when its state says so; see the canonical
         * constructor for the parameters.
         *
         * @param vesselId the database id
         * @param code the ID from the fleet file
         * @param name the vessel name
         * @param position the current position
         * @param speedKnots the speed in knots
         * @param heading the heading in degrees
         * @param fuelT the fuel on board in tons
         * @param status the vessel status
         * @param state the colour state
         * @param destinationPortId the destination port id, or {@code null}
         * @param destination the destination name, or {@code null}
         * @param voyageStatus the voyage status, or {@code null}
         * @param alerts the active alerts, most severe first
         * @param atPort the port the vessel is at, or {@code null}
         */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, atPort, state == VesselState.LOW_FUEL, null);
        }

        /**
         * A vessel without a known time of the last position change; see the canonical constructor.
         *
         * @param vesselId the database id
         * @param code the ID from the fleet file
         * @param name the vessel name
         * @param position the current position
         * @param speedKnots the speed in knots
         * @param heading the heading in degrees
         * @param fuelT the fuel on board in tons
         * @param status the vessel status
         * @param state the colour state
         * @param destinationPortId the destination port id, or {@code null}
         * @param destination the destination name, or {@code null}
         * @param voyageStatus the voyage status, or {@code null}
         * @param alerts the active alerts, most severe first
         * @param atPort the port the vessel is at, or {@code null}
         * @param lowFuel whether the droplet badge is drawn
         * @param atPortZone the zone the port lies in, or {@code null}
         */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort, boolean lowFuel, String atPortZone) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, atPort, lowFuel, atPortZone, null);
        }

        /**
         * Returns the most severe alert, or {@code null} if the vessel has no active alert.
         *
         * @return the most severe alert, or {@code null} if the vessel has no active alert
         */
        public AlertMark worstAlert() {
            return alerts.isEmpty() ? null : alerts.get(0);
        }
    }

    /**
     * The route of an active voyage (FR-53). The first {@code exitLegPoints} points form the exit leg
     * out of a restricted area (FR-68), which is drawn in its own colour; 0 means there is none.
     *
     * @param voyageId the voyage id
     * @param vesselId the vessel of the voyage
     * @param points the route from origin to destination
     * @param exitLegPoints how many points at the start belong to the exit leg
     * @param distanceNm the route length in nautical miles
     */
    public record RouteLine(int voyageId, int vesselId, List<GeoPoint> points, int exitLegPoints,
            double distanceNm) {
        /**
         * Checks the route line and copies its points.
         *
         * @throws IllegalArgumentException if {@code exitLegPoints} is negative or too large
         */
        public RouteLine {
            points = List.copyOf(points);
            if (exitLegPoints < 0 || exitLegPoints > points.size()) {
                throw new IllegalArgumentException("Invalid number of exit-leg points: " + exitLegPoints);
            }
        }
    }

    /**
     * A restricted area on the map: active (FR-22), or inactive in the Administrator's snapshot.
     *
     * @param areaId the database id
     * @param name the area name
     * @param description the description, may be {@code null}
     * @param riskLevel the risk level
     * @param corners the corners of the polygon
     */
    public record ZoneShape(int areaId, String name, String description, RiskLevel riskLevel,
            List<GeoPoint> corners) {
        /**
         * Checks the zone shape and copies its corners.
         *
         * @throws NullPointerException if the name, risk level or corners are {@code null}
         */
        public ZoneShape {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(riskLevel, "riskLevel");
            corners = List.copyOf(corners);
        }
    }
}
