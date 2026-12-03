package com.fleetops.service.fleet;

import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.repository.AlertRepository;
import com.fleetops.repository.AssistanceRequestRepository;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.VoyageRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.MapSnapshot.AlertMark;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Collects what the live map shows (FR-53) into one MapSnapshot, for every role. */
public class MapService {

    private static final Set<AlertType> BLOCKED_TYPES = EnumSet.of(AlertType.NO_ROUTE,
            AlertType.RESTRICTED_AREA_CONFLICT, AlertType.VESSEL_IN_RESTRICTED_AREA);

    private static final Set<AlertType> HELP_TYPES = EnumSet.of(AlertType.HELP_REQUEST,
            AlertType.HELP_REQUEST_REMINDER);

    private final VesselRepository vessels;
    private final PortRepository ports;
    private final RestrictedAreaRepository areas;
    private final VoyageRepository voyages;
    private final AlertRepository alerts;
    private final AssistanceRequestRepository requests;
    private final AuthService auth;
    private final PositionCheck positions;

    /** Creates the service. */
    public MapService(VesselRepository vessels, PortRepository ports, RestrictedAreaRepository areas,
            VoyageRepository voyages, AlertRepository alerts, AssistanceRequestRepository requests, AuthService auth) {
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.areas = Objects.requireNonNull(areas, "areas");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.positions = null;
    }

    /** Creates the service with the position check (FR-14). */
    public MapService(VesselRepository vessels, PortRepository ports, RestrictedAreaRepository areas,
            VoyageRepository voyages, AlertRepository alerts, AssistanceRequestRepository requests, AuthService auth,
            PositionCheck positions) {
        this.vessels = Objects.requireNonNull(vessels, "vessels");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.areas = Objects.requireNonNull(areas, "areas");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.alerts = Objects.requireNonNull(alerts, "alerts");
        this.requests = Objects.requireNonNull(requests, "requests");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.positions = Objects.requireNonNull(positions, "positions");
    }

    /** Returns what the current user's map shows now. */
    public MapSnapshot snapshot() {
        User user = AccessControl.requireLoggedIn(auth.currentUser());
        List<RestrictedArea> zones = areas.findActive();
        List<Vessel> visible = visibleVessels(user);
        Set<Integer> ids = new HashSet<>();
        visible.forEach(v -> ids.add(v.getVesselId()));

        Map<Integer, Voyage> voyageOf = new LinkedHashMap<>();
        for (Voyage voyage : voyages.findActive()) {
            int vesselId = voyage.getVessel().getVesselId();
            if (ids.contains(vesselId)) {
                voyageOf.putIfAbsent(vesselId, voyage);
            }
        }
        Map<Integer, List<Alert>> alertsOf = new HashMap<>();
        for (Alert alert : alerts.findOpen()) {
            int vesselId = alert.getVessel().getVesselId();
            if (ids.contains(vesselId)) {
                alertsOf.computeIfAbsent(vesselId, k -> new ArrayList<>()).add(alert);
            }
        }
        Set<Integer> helpRequested = new HashSet<>();
        for (AssistanceRequest request : requests.findOpen()) {
            helpRequested.add(request.getVessel().getVesselId());
        }

        List<PortMark> portMarks = portMarks();
        double tolerance = positions == null ? PositionCheck.DEFAULT_TOLERANCE_NM : positions.toleranceNm();
        List<VesselMark> vesselMarks = new ArrayList<>();
        for (Vessel vessel : visible) {
            int id = vessel.getVesselId();
            List<Alert> own = alertsOf.getOrDefault(id, List.of());
            PortMark atPort = PortProximity.portAt(vessel.getPosition(), portMarks, PortMark::location, tolerance).orElse(null);
            MarkerRules.Marker marker = markerOf(vessel, voyageOf.get(id), own, helpRequested.contains(id), zones, atPort);
            String atPortZone = atPort == null ? null : zones.stream().filter(z -> z.contains(atPort.location()))
                    .map(RestrictedArea::getName).findFirst().orElse(null);
            vesselMarks.add(toMark(vessel, voyageOf.get(id), own, marker, atPort, atPortZone));
        }
        List<RouteLine> routes = new ArrayList<>();
        for (Voyage voyage : voyageOf.values()) {
            RouteLine line = toLine(voyage);
            if (line != null) {
                routes.add(line);
            }
        }
        List<ZoneShape> inactive = user.hasRole(Role.ADMINISTRATOR)
                ? areas.findAll().stream().filter(a -> !a.isActive()).map(MapService::toShape).toList()
                : List.of();
        return new MapSnapshot(waterCorners(), portMarks, vesselMarks, routes,
                zones.stream().map(MapService::toShape).toList(), inactive);
    }

    static MarkerRules.Marker markerOf(Vessel vessel, Voyage voyage, List<Alert> openAlerts, boolean openHelpRequest,
            List<RestrictedArea> activeZones, PortMark atPort) {
        boolean help = openHelpRequest || hasType(openAlerts, HELP_TYPES);
        boolean insideZone = activeZones.stream().anyMatch(z -> z.contains(vessel.getPosition()));
        boolean noRoute = voyage != null && voyage.getRouteStatus() == RouteStatus.NO_ROUTE;
        boolean blocked = noRoute || hasType(openAlerts, BLOCKED_TYPES);
        boolean fuelCheckFailed = voyage != null && Boolean.FALSE.equals(voyage.getFuelSufficient());
        boolean lowFuel = fuelCheckFailed || vessel.getFuelCurrentT() <= 0
                || hasType(openAlerts, EnumSet.of(AlertType.LOW_FUEL));
        boolean atDestination = atPort != null && voyage != null && voyage.getDestination() != null
                && voyage.getDestination().getPortId() == atPort.portId();
        boolean waiting = voyage != null && (noRoute || voyage.getStatus() == VoyageStatus.HELD
                || voyage.getStatus() == VoyageStatus.DIVERTED);
        return MarkerRules.marker(new MarkerRules.Facts(help, insideZone, lowFuel, blocked, atPort != null, atDestination,
                waiting));
    }

    private List<Vessel> visibleVessels(User user) {
        if (user.hasRole(Role.VESSEL_OPERATOR)) {
            Vessel own = vessels.findByOperator(user.getUserId());
            return own == null || own.getStatus() == VesselStatus.RETIRED || own.getPosition() == null
                    ? List.of() : List.of(own);
        }
        return vessels.findAll().stream()
                .filter(v -> v.getStatus() != VesselStatus.RETIRED && v.getPosition() != null)
                .sorted(Comparator.comparing(Vessel::getVesselId))
                .toList();
    }

    private List<GeoPoint> waterCorners() {
        NavigableArea water = ports.getNavigableArea();
        return water == null ? List.of() : water.getVertices();
    }

    private List<PortMark> portMarks() {
        return ports.findAll().stream()
                .filter(p -> p.isActive() && p.getLocation() != null)
                .sorted(Comparator.comparing(Port::getPortId))
                .map(p -> new PortMark(p.getPortId(), p.getCode(), p.getName(), p.getLocation()))
                .toList();
    }

    private static VesselMark toMark(Vessel vessel, Voyage voyage, List<Alert> own, MarkerRules.Marker marker,
            PortMark atPort, String atPortZone) {
        List<AlertMark> alertMarks = own.stream()
                .sorted(Comparator.comparing(Alert::getSeverity).reversed()
                        .thenComparing(Alert::getAlertId))
                .map(a -> new AlertMark(a.getType(), a.getSeverity(), a.getMessage()))
                .toList();
        Port destination = voyage == null ? null : voyage.getDestination();
        return new VesselMark(vessel.getVesselId(), vessel.getCode(), vessel.getName(), vessel.getPosition(),
                vessel.getSpeedKnots(), vessel.getHeading(), vessel.getFuelCurrentT(), vessel.getStatus(), marker.state(),
                destination == null ? null : destination.getPortId(),
                destination == null ? null : destination.getName(),
                voyage == null ? null : voyage.getStatus(), alertMarks, atPort, marker.droplet(), atPortZone,
                vessel.getPositionUpdatedAt());
    }

    private static RouteLine toLine(Voyage voyage) {
        List<Waypoint> route = voyage.getRoute();
        if (route.size() < 2) {
            return null;
        }
        List<GeoPoint> points = route.stream().map(Waypoint::getPoint).toList();
        int exitLegPoints = (int) route.stream().takeWhile(Waypoint::isExitLeg).count();
        double distance = voyage.getDistanceNm() != null ? voyage.getDistanceNm() : length(points);
        return new RouteLine(voyage.getVoyageId(), voyage.getVessel().getVesselId(), points, exitLegPoints, distance);
    }

    private static double length(List<GeoPoint> points) {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += points.get(i - 1).distanceNmTo(points.get(i));
        }
        return total;
    }

    private static ZoneShape toShape(RestrictedArea area) {
        return new ZoneShape(area.getAreaId(), area.getName(), area.getDescription(), area.getRiskLevel(),
                area.getVertices());
    }

    private static boolean hasType(List<Alert> list, Set<AlertType> types) {
        return list.stream().anyMatch(a -> types.contains(a.getType()));
    }
}
