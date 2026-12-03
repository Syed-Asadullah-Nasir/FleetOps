package com.fleetops.service.voyage;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.RestrictedArea;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.NoRouteAvailableException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.RestrictedAreaRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.PositionCheck;
import com.fleetops.strategy.route.ExitRouteStrategy;
import com.fleetops.strategy.route.LeastExposureRouter;
import com.fleetops.strategy.route.MinExposureRouter;
import com.fleetops.strategy.route.RouteResult;
import com.fleetops.strategy.route.RouteStrategy;
import com.fleetops.strategy.route.VisibilityGraphRouteStrategy;
import com.fleetops.strategy.route.ZoneExposure;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.operation.distance.DistanceOp;

/** Calculates routes using the navigable water and active restricted areas. */
public class RoutingService {

    public static final String CAUSE_BLOCKED = "Blocked by an active restricted area";
    public static final String CAUSE_NO_CONNECTION = "No connection inside the navigable water, even without restricted areas";
    public static final double ENTRY_TOLERANCE_NM = 0.01;

    private static final GeometryFactory FACTORY = new GeometryFactory();

    private static final double[] INSETS_DEG = {1e-6, 1e-5, 1e-4};

    private final RestrictedAreaRepository areas;
    private final PortRepository ports;
    private final PositionCheck positions;
    private final AuthService auth;
    private final RouteStrategy exitStrategy;
    private RouteStrategy strategy;

    /** Creates the service with the visibility-graph strategy and the exit-route strategy. */
    public RoutingService(RestrictedAreaRepository areas, PortRepository ports, PositionCheck positions, AuthService auth) {
        this(areas, ports, positions, auth, new VisibilityGraphRouteStrategy(), new ExitRouteStrategy());
    }

    /** Creates the service with given strategies. */
    public RoutingService(RestrictedAreaRepository areas, PortRepository ports, PositionCheck positions, AuthService auth,
            RouteStrategy strategy, RouteStrategy exitStrategy) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = Objects.requireNonNull(strategy, "strategy");
        this.exitStrategy = Objects.requireNonNull(exitStrategy, "exitStrategy");
    }

    /** Replaces the strategy for normal routes (Strategy pattern, NFR-16). */
    public void setStrategy(RouteStrategy routeStrategy) {
        this.strategy = Objects.requireNonNull(routeStrategy, "routeStrategy");
    }

    /** Calculates the route from a vessel's current position to a port (FR-25). */
    public RouteResult calculate(Vessel vessel, Port destination) {
        Objects.requireNonNull(vessel, "vessel");
        return route(vessel.getPosition(), vessel.getName(), destination, true);
    }

    /** Calculates the route between two ports (FR-25). */
    public RouteResult calculate(Port origin, Port destination) {
        Objects.requireNonNull(origin, "origin");
        return route(origin.getLocation(), origin.getName(), destination, true);
    }

    /** Calculates the route from a position to a port (FR-25). */
    public RouteResult calculate(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return route(from, from.toString(), destination, true);
    }

    /** Calculates a route inside the navigable water that ignores the restricted areas, for an override (FR-29). */
    public RouteResult calculateIgnoringZones(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return route(from, from.toString(), destination, false);
    }

    /** Calculates an exit route for a vessel inside a restricted area (FR-68). */
    public RouteResult calculateExit(Vessel vessel, Port destination) {
        Objects.requireNonNull(vessel, "vessel");
        return exit(vessel.getPosition(), vessel.getName(), destination);
    }

    /** Calculates an exit route from a position (FR-68, FR-69). */
    public RouteResult calculateExitFrom(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return exit(from, from.toString(), destination);
    }

    /** Calculates the route with the least distance inside restricted areas. */
    public RouteResult calculateLeastExposure(GeoPoint from, Port destination) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(destination, "destination");
        NavigableArea area = navigableArea();
        GeoPoint start = onWater(area, from);
        GeoPoint end = onWater(area, destination.getLocation());
        try {
            RouteResult route = new LeastExposureRouter(strategy).findRoute(start, end, area, areas.findActive());
            return join(from, route, destination.getLocation(), end);
        } catch (NoRouteAvailableException e) {
            throw new NoRouteAvailableException(from.toString(), destination.getName(), CAUSE_NO_CONNECTION + ": " + e.getReason());
        }
    }

    /** Calculates the route that crosses restricted areas as little as possible (FR-29). */
    public RouteResult calculateMinExposure(GeoPoint from, Port destination) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(destination, "destination");
        NavigableArea area = navigableArea();
        GeoPoint start = onWater(area, from);
        GeoPoint end = onWater(area, destination.getLocation());
        List<RestrictedArea> zones = areas.findActive();
        RouteResult best = null;
        double bestInside = 0;
        for (java.util.function.Supplier<RouteResult> candidate : List.<java.util.function.Supplier<RouteResult>>of(
                () -> new MinExposureRouter().findRoute(start, end, area, zones),
                () -> new LeastExposureRouter(strategy).findRoute(start, end, area, zones))) {
            try {
                RouteResult route = candidate.get();
                double inside = ZoneExposure.insideNm(route, zones);
                boolean better = best == null || inside < bestInside - 0.01
                        || (Math.abs(inside - bestInside) <= 0.01 && route.getDistanceNm() < best.getDistanceNm() - 0.01);
                if (better) {
                    best = route;
                    bestInside = inside;
                }
            } catch (NoRouteAvailableException none) {
                // This router found nothing; the other may.
            }
        }
        if (best == null) {
            throw new NoRouteAvailableException(from.toString(), destination.getName(),
                    CAUSE_NO_CONNECTION + ": there is no path through the navigable water, not even through restricted areas.");
        }
        return join(from, best, destination.getLocation(), end);
    }

    /** Returns how far a route sails inside the active restricted areas. */
    public double insideZonesNm(RouteResult route) {
        return ZoneExposure.insideNm(route, areas.findActive());
    }

    /** Tells whether a route enters a restricted area after its exit leg. */
    public boolean entersActiveZone(RouteResult route) {
        return ZoneExposure.insideNmAfterExitLeg(route, areas.findActive()) > ENTRY_TOLERANCE_NM;
    }

    /** Returns the position tolerance (FR-14), which also decides whether a vessel is at a port. */
    public double positionToleranceNm() {
        return positions.toleranceNm();
    }

    /** Tells whether a position lies inside an active restricted area or on its edge. */
    public boolean isInsideActiveZone(GeoPoint point) {
        Objects.requireNonNull(point, "point");
        return areas.findActive().stream().anyMatch(zone -> zone.contains(point));
    }

    private RouteResult exit(GeoPoint from, String fromLabel, Port destination) {
        AccessControl.requireLoggedIn(auth.currentUser());
        NavigableArea area = navigableArea();
        List<RestrictedArea> zones = areas.findActive();
        GeoPoint start = onWater(area, from);
        GeoPoint end = destination == null ? null : onWater(area, destination.getLocation());
        try {
            RouteResult route = exitStrategy.findRoute(start, end, area, zones);
            return join(from, route, destination == null ? null : destination.getLocation(), end);
        } catch (NoRouteAvailableException e) {
            throw new NoRouteAvailableException(fromLabel, destination == null ? "a safe position" : destination.getName(),
                    e.getReason());
        }
    }

    private RouteResult route(GeoPoint from, String fromLabel, Port destination, boolean withZones) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(destination, "destination");
        NavigableArea area = navigableArea();
        List<RestrictedArea> zones = withZones ? areas.findActive() : List.of();
        GeoPoint start = onWater(area, from);
        GeoPoint end = onWater(area, destination.getLocation());
        try {
            return join(from, strategy.findRoute(start, end, area, zones), destination.getLocation(), end);
        } catch (NoRouteAvailableException blocked) {
            throw new NoRouteAvailableException(fromLabel, destination.getName(), cause(start, end, area, zones) + ": " + blocked.getReason());
        }
    }

    private String cause(GeoPoint start, GeoPoint end, NavigableArea area, List<RestrictedArea> zones) {
        if (zones.isEmpty()) {
            return CAUSE_NO_CONNECTION;
        }
        try {
            strategy.findRoute(start, end, area, List.of());
            return CAUSE_BLOCKED;
        } catch (NoRouteAvailableException stillNone) {
            return CAUSE_NO_CONNECTION;
        }
    }

    private static RouteResult join(GeoPoint from, RouteResult route, GeoPoint to, GeoPoint snappedTo) {
        List<GeoPoint> points = new ArrayList<>(route.getPoints());
        int exitLegPoints = (int) route.getWaypoints().stream().takeWhile(w -> w.isExitLeg()).count();
        boolean changed = false;
        if (!points.get(0).equals(from)) {
            points.add(0, from);
            exitLegPoints = exitLegPoints == 0 ? 0 : exitLegPoints + 1;
            changed = true;
        }
        if (to != null && !to.equals(snappedTo)) {
            points.add(to);
            changed = true;
        }
        return changed ? RouteResult.of(points, exitLegPoints) : route;
    }

    private NavigableArea navigableArea() {
        NavigableArea area = ports.getNavigableArea();
        if (area == null) {
            throw new ValidationException("navigableArea", "No navigable water has been imported yet. Please import the fleet file first.");
        }
        return area;
    }

    private GeoPoint onWater(NavigableArea area, GeoPoint point) {
        if (area.contains(point) || positions.distanceOutsideNm(area, point) > positions.toleranceNm()) {
            return point;
        }
        Polygon polygon = polygon(area.getVertices());
        Coordinate outside = new Coordinate(point.getLng(), point.getLat());
        Coordinate edge = DistanceOp.nearestPoints(polygon, FACTORY.createPoint(outside))[0];
        double dx = edge.x - outside.x;
        double dy = edge.y - outside.y;
        double length = Math.hypot(dx, dy);
        for (double inset : INSETS_DEG) {
            GeoPoint candidate = length == 0 ? new GeoPoint(edge.y, edge.x)
                    : new GeoPoint(edge.y + dy / length * inset, edge.x + dx / length * inset);
            if (area.contains(candidate)) {
                return candidate;
            }
        }
        return point;
    }

    private static Polygon polygon(List<GeoPoint> vertices) {
        int count = vertices.size();
        boolean closed = vertices.get(0).equals(vertices.get(count - 1));
        int distinct = closed ? count - 1 : count;
        Coordinate[] ring = new Coordinate[distinct + 1];
        for (int i = 0; i < distinct; i++) {
            ring[i] = new Coordinate(vertices.get(i).getLng(), vertices.get(i).getLat());
        }
        ring[distinct] = new Coordinate(ring[0]);
        return FACTORY.createPolygon(ring);
    }
}
