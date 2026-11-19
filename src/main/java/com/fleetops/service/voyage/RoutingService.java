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

/**
 * Calculates routes for voyages with the current navigable water and the active restricted areas
 * (FR-25, FR-26, FR-68, FR-75). The algorithm is a {@link RouteStrategy} given to the constructor
 * (Strategy pattern, NFR-16).
 *
 * <p>A position that lies just outside the navigable water but within the position tolerance (FR-14)
 * still counts as inside: the route starts (or ends) at the nearest point of the water and the real
 * position is joined to it with a short first (or last) leg.
 *
 * <p>When no route exists, the message states the cause (FR-75): either an active restricted area blocks
 * the way, or there is no connection inside the navigable water even without restricted areas.
 */
public class RoutingService {

    /** Cause of "No route available" when a restricted area blocks the way (FR-75). */
    public static final String CAUSE_BLOCKED = "Blocked by an active restricted area";

    /** Cause of "No route available" when the water itself has no connection (FR-75). */
    public static final String CAUSE_NO_CONNECTION = "No connection inside the navigable water, even without restricted areas";

    /**
     * Distance inside active areas after the exit leg, in nautical miles, below which a route does not count
     * as entering an area: rounding of the geometry, not a real entry.
     */
    public static final double ENTRY_TOLERANCE_NM = 0.01;

    private static final GeometryFactory FACTORY = new GeometryFactory();

    /** How far a snapped point is moved into the water, in degrees (about 0.1 m, 1 m and 10 m). */
    private static final double[] INSETS_DEG = {1e-6, 1e-5, 1e-4};

    private final RestrictedAreaRepository areas;
    private final PortRepository ports;
    private final PositionCheck positions;
    private final AuthService auth;
    private final RouteStrategy exitStrategy;
    private RouteStrategy strategy;

    /**
     * Creates the service with the visibility-graph strategy and the exit-route strategy.
     *
     * @param areas where the restricted areas are stored
     * @param ports where the navigable water is stored
     * @param positions gives the position tolerance
     * @param auth tells who is logged in
     */
    public RoutingService(RestrictedAreaRepository areas, PortRepository ports, PositionCheck positions, AuthService auth) {
        this(areas, ports, positions, auth, new VisibilityGraphRouteStrategy(), new ExitRouteStrategy());
    }

    /**
     * Creates the service with given strategies.
     *
     * @param areas where the restricted areas are stored
     * @param ports where the navigable water is stored
     * @param positions gives the position tolerance
     * @param auth tells who is logged in
     * @param strategy calculates normal routes
     * @param exitStrategy calculates routes for vessels inside a restricted area
     */
    public RoutingService(RestrictedAreaRepository areas, PortRepository ports, PositionCheck positions, AuthService auth,
            RouteStrategy strategy, RouteStrategy exitStrategy) {
        this.areas = Objects.requireNonNull(areas, "areas");
        this.ports = Objects.requireNonNull(ports, "ports");
        this.positions = Objects.requireNonNull(positions, "positions");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = Objects.requireNonNull(strategy, "strategy");
        this.exitStrategy = Objects.requireNonNull(exitStrategy, "exitStrategy");
    }

    /**
     * Replaces the strategy for normal routes (Strategy pattern, NFR-16).
     *
     * @param routeStrategy the new strategy
     */
    public void setStrategy(RouteStrategy routeStrategy) {
        this.strategy = Objects.requireNonNull(routeStrategy, "routeStrategy");
    }

    /**
     * Calculates the route from a vessel's current position to a port (FR-25).
     *
     * @param vessel the vessel
     * @param destination the destination port
     * @return the route
     * @throws NoRouteAvailableException if there is none; the reason starts with the cause (FR-75)
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculate(Vessel vessel, Port destination) {
        Objects.requireNonNull(vessel, "vessel");
        return route(vessel.getPosition(), vessel.getName(), destination, true);
    }

    /**
     * Calculates the route between two ports (FR-25).
     *
     * @param origin the origin port
     * @param destination the destination port
     * @return the route
     * @throws NoRouteAvailableException if there is none; the reason starts with the cause (FR-75)
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculate(Port origin, Port destination) {
        Objects.requireNonNull(origin, "origin");
        return route(origin.getLocation(), origin.getName(), destination, true);
    }

    /**
     * Calculates the route from a position to a port (FR-25).
     *
     * @param from the start position
     * @param destination the destination port
     * @return the route
     * @throws NoRouteAvailableException if there is none; the reason starts with the cause (FR-75)
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculate(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return route(from, from.toString(), destination, true);
    }

    /**
     * Calculates a route inside the navigable water that ignores the restricted areas, for an override
     * (FR-29).
     *
     * @param from the start position
     * @param destination the destination port
     * @return the route
     * @throws NoRouteAvailableException if even the water alone has no connection
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculateIgnoringZones(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return route(from, from.toString(), destination, false);
    }

    /**
     * Calculates an exit route for a vessel inside an active restricted area: an exit leg to the nearest
     * safe point and then the route to the destination (FR-68). For a vessel outside every area it is
     * the normal route.
     *
     * @param vessel the vessel
     * @param destination the destination port, or {@code null} for the exit leg only
     * @return the route; its first waypoints are marked as exit leg if the vessel was inside an area
     * @throws NoRouteAvailableException if there is no exit path or no route after it (FR-26, FR-27)
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculateExit(Vessel vessel, Port destination) {
        Objects.requireNonNull(vessel, "vessel");
        return exit(vessel.getPosition(), vessel.getName(), destination);
    }

    /**
     * Calculates an exit route from a position, for example a planned origin port that lies inside an
     * active restricted area (FR-68, FR-69). Works like {@link #calculateExit(Vessel, Port)}.
     *
     * @param from the start position
     * @param destination the destination port, or {@code null} for the exit leg only
     * @return the route; its first waypoints are marked as exit leg if the start was inside an area
     * @throws NoRouteAvailableException if there is no exit path or no route after it (FR-26, FR-27)
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
    public RouteResult calculateExitFrom(GeoPoint from, Port destination) {
        Objects.requireNonNull(from, "from");
        return exit(from, from.toString(), destination);
    }

    /**
     * Calculates the route that sails the least distance inside active restricted areas, then the
     * shortest, for diversion options when the start or the destination lies inside an area. Unlike the
     * other calculations, the route may cross an active area; {@link #insideZonesNm(RouteResult)} tells how
     * far.
     *
     * @param from the start position; it may lie inside an active area
     * @param destination the destination port; it may lie inside an active area
     * @return the route; an exit leg at its start is marked
     * @throws NoRouteAvailableException if not even the navigable water alone connects the two points
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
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

    /**
     * Calculates the route that crosses the active restricted areas as little as possible, for the
     * "Proceed through the restricted area" option and the Dispatcher override (FR-29, approved extension
     * FR-90): the fewest nautical miles inside the areas first, then the shortest. It is the better of the
     * route of {@link MinExposureRouter}, which may bend at the corners of the areas, and the route of
     * {@link #calculateLeastExposure}, which starts with an exit leg when the vessel is inside an area.
     *
     * @param from the start position; it may lie inside an active area
     * @param destination the destination port; it may lie inside an active area
     * @return the route
     * @throws NoRouteAvailableException if not even the navigable water alone connects the two points
     * @throws ValidationException if no navigable water has been imported yet
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     */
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
                // this router found nothing; the other may
            }
        }
        if (best == null) {
            throw new NoRouteAvailableException(from.toString(), destination.getName(),
                    CAUSE_NO_CONNECTION + ": there is no path through the navigable water, not even through restricted areas.");
        }
        return join(from, best, destination.getLocation(), end);
    }

    /**
     * Returns how far a route sails inside the active restricted areas.
     *
     * @param route the route
     * @return the distance in nautical miles, 0 for a route that touches no active area
     */
    public double insideZonesNm(RouteResult route) {
        return ZoneExposure.insideNm(route, areas.findActive());
    }

    /**
     * Tells whether a route enters an active restricted area after its exit leg, so that choosing it needs
     * an override with a written reason (FR-29, FR-68, FR-69). The exit leg out of an area is allowed.
     *
     * @param route the route
     * @return {@code true} if the route sails more than {@value #ENTRY_TOLERANCE_NM} NM inside active areas
     *         after its exit leg
     */
    public boolean entersActiveZone(RouteResult route) {
        return ZoneExposure.insideNmAfterExitLeg(route, areas.findActive()) > ENTRY_TOLERANCE_NM;
    }

    /**
     * Returns the position tolerance (FR-14), which also decides whether a vessel is at a port.
     *
     * @return the tolerance in nautical miles
     */
    public double positionToleranceNm() {
        return positions.toleranceNm();
    }

    /**
     * Tells whether a position lies inside an active restricted area or on its edge.
     *
     * @param point the position
     * @return {@code true} if it lies inside at least one active area
     */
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

    /** Tells whether the restricted areas are the reason there is no route (FR-75). */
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

    /** Adds the real start and end when they were moved onto the water. */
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

    /**
     * Returns the point itself if it lies in the water; a point just inside the water if it lies outside
     * but within the tolerance (FR-14); otherwise the point itself, which the strategy then rejects.
     */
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
