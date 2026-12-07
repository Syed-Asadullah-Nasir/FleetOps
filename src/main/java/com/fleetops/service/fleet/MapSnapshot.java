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

/** Everything the live map shows at one moment (FR-53), as immutable values made by MapService. */
public record MapSnapshot(List<GeoPoint> water, List<PortMark> ports, List<VesselMark> vessels,
        List<RouteLine> routes, List<ZoneShape> zones, List<ZoneShape> inactiveZones) {

    /** Copies every list, so the snapshot cannot change afterwards. */
    public MapSnapshot {
        water = List.copyOf(water);
        ports = List.copyOf(ports);
        vessels = List.copyOf(vessels);
        routes = List.copyOf(routes);
        zones = List.copyOf(zones);
        inactiveZones = List.copyOf(inactiveZones);
    }

    /** Creates a snapshot without inactive areas, as every role except the Administrator gets it. */
    public MapSnapshot(List<GeoPoint> water, List<PortMark> ports, List<VesselMark> vessels, List<RouteLine> routes,
            List<ZoneShape> zones) {
        this(water, ports, vessels, routes, zones, List.of());
    }

    /** Returns a snapshot with nothing in it, for example before the first load. */
    public static MapSnapshot empty() {
        return new MapSnapshot(List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /** Finds a vessel of this snapshot. */
    public VesselMark vessel(int vesselId) {
        return vessels.stream().filter(v -> v.vesselId() == vesselId).findFirst().orElse(null);
    }

    /** Finds the route of a vessel's active voyage. */
    public RouteLine routeOf(int vesselId) {
        return routes.stream().filter(r -> r.vesselId() == vesselId).findFirst().orElse(null);
    }

    /** The colour state of a vessel on the map (FR-54): what the Dispatcher must do. */
    public enum VesselState {
        NORMAL("Normal"),
        LOW_FUEL("Low fuel"),
        ROUTE_BLOCKED("Route blocked"),
        HELP_REQUESTED("Help requested"),
        SHELTERING("At port, waiting for a route");

        private final String label;

        VesselState(String label) {
            this.label = label;
        }

        /** Returns the words used on the map, in the legend and in the tables, for example "Route blocked". */
        public String label() {
            return label;
        }
    }

    /** A port on the map. */
    public record PortMark(int portId, String code, String name, GeoPoint location) {
        /** Checks the port mark. */
        public PortMark {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(location, "location");
        }
    }

    /** An open or acknowledged alert of a vessel, shown as a badge on the map (FR-43, FR-53). */
    public record AlertMark(AlertType type, AlertSeverity severity, String message) {
        /** Checks the alert mark. */
        public AlertMark {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(severity, "severity");
        }
    }

    /** A vessel on the map with the details shown when it is selected (FR-55). */
    public record VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots,
            double heading, double fuelT, VesselStatus status, VesselState state, Integer destinationPortId,
            String destination, VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort, boolean lowFuel,
            String atPortZone, LocalDateTime positionUpdatedAt) {
        /** Checks the vessel mark and copies its alert list. */
        public VesselMark {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(state, "state");
            alerts = List.copyOf(alerts);
        }

        /** A vessel at sea, not at a port; see the canonical constructor for the parameters. */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, null);
        }

        /** Creates a vessel at a port outside every zone. */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, atPort, state == VesselState.LOW_FUEL, null);
        }

        /** A vessel without a known time of the last position change; see the canonical constructor. */
        public VesselMark(int vesselId, String code, String name, GeoPoint position, double speedKnots, double heading,
                double fuelT, VesselStatus status, VesselState state, Integer destinationPortId, String destination,
                VoyageStatus voyageStatus, List<AlertMark> alerts, PortMark atPort, boolean lowFuel, String atPortZone) {
            this(vesselId, code, name, position, speedKnots, heading, fuelT, status, state, destinationPortId,
                    destination, voyageStatus, alerts, atPort, lowFuel, atPortZone, null);
        }

        /** Returns the most severe alert, or null if the vessel has no active alert. */
        public AlertMark worstAlert() {
            return alerts.isEmpty() ? null : alerts.get(0);
        }
    }

    /** The route of an active voyage (FR-53). */
    public record RouteLine(int voyageId, int vesselId, List<GeoPoint> points, int exitLegPoints,
            double distanceNm) {
        /** Checks the route line and copies its points. */
        public RouteLine {
            points = List.copyOf(points);
            if (exitLegPoints < 0 || exitLegPoints > points.size()) {
                throw new IllegalArgumentException("Invalid number of exit-leg points: " + exitLegPoints);
            }
        }
    }

    /** A restricted area on the map: active (FR-22), or inactive in the Administrator's snapshot. */
    public record ZoneShape(int areaId, String name, String description, RiskLevel riskLevel,
            List<GeoPoint> corners) {
        /** Checks the zone shape and copies its corners. */
        public ZoneShape {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(riskLevel, "riskLevel");
            corners = List.copyOf(corners);
        }
    }
}
