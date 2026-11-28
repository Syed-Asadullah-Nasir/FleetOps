package com.fleetops.strategy.route;

import static com.fleetops.strategy.route.RouteFixtures.CORNERS;
import static com.fleetops.strategy.route.RouteFixtures.WATER;
import static com.fleetops.strategy.route.RouteFixtures.inactiveZone;
import static com.fleetops.strategy.route.RouteFixtures.p;
import static com.fleetops.strategy.route.RouteFixtures.zone;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.RestrictedArea;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RouteGraphBuilderTest {

    private final RouteGraphBuilder builder = new RouteGraphBuilder();

    @Test
    void withoutZonesTheNodesAreTheCornersOfTheWater() {
        RouteGraph graph = builder.build(WATER, List.of());

        assertEquals(new HashSet<>(CORNERS), new HashSet<>(graph.getNodes()));
    }

    @Test
    void aClosedWaterPolygonGivesNoDuplicateNode() {
        List<GeoPoint> closed = new ArrayList<>(CORNERS);
        closed.add(CORNERS.get(0));

        RouteGraph graph = builder.build(new NavigableArea("closed", closed), List.of());

        assertEquals(CORNERS.size(), graph.getNodes().size());
    }

    @Test
    void cornersAreJoinedOnlyWhenTheLineStaysInTheWater() {
        RouteGraph graph = builder.build(WATER, List.of());

        assertTrue(graph.neighbors(p(2.2, 4)).contains(p(2.2, 6)), "along the corridor edge");
        assertTrue(graph.neighbors(p(2.2, 4)).contains(p(1.8, 6)), "diagonally through the corridor");
        assertFalse(graph.neighbors(p(4, 4)).contains(p(4, 6)), "across the land north of the corridor");
        assertFalse(graph.neighbors(p(4, 0)).contains(p(4, 10)), "across both basins and the land");
        assertTrue(graph.neighbors(p(0, 0)).contains(p(4, 4)), "diagonal of the west basin");
    }

    @Test
    void everyEdgeGoesBothWays() {
        RouteGraph graph = builder.build(WATER, List.of(zone("Reef", 1, 1.5, 3, 2.5)));

        for (GeoPoint node : graph.getNodes()) {
            for (GeoPoint neighbour : graph.neighbors(node)) {
                assertTrue(graph.neighbors(neighbour).contains(node), node + " <-> " + neighbour);
            }
        }
    }

    @Test
    void anActiveZoneAddsMarginCornersJustOutsideIt() {
        RestrictedArea reef = zone("Reef", 1, 1.5, 3, 2.5);
        double m = RouteGraphBuilder.DEFAULT_ZONE_MARGIN_DEG;

        RouteGraph graph = builder.build(WATER, List.of(reef));

        assertEquals(CORNERS.size() + 4, graph.getNodes().size());
        assertTrue(containsNear(graph, p(1 - m, 1.5 - m)), "south-west corner of the margin");
        assertTrue(containsNear(graph, p(3 + m, 2.5 + m)), "north-east corner of the margin");
        assertTrue(graph.getNodes().stream().noneMatch(reef::contains), "no node inside or on the zone");
    }

    @Test
    void edgesThatWouldTouchAnActiveZoneAreLeftOut() {
        RouteGraph graph = builder.build(WATER, List.of(zone("Reef", 1, 1.5, 3, 2.5)));

        assertFalse(graph.neighbors(p(0, 0)).contains(p(4, 4)), "the diagonal now crosses the zone");
        assertTrue(graph.neighbors(p(0, 0)).contains(p(4, 0)), "the west edge is still free");
    }

    @Test
    void inactiveZonesAreIgnored() {
        RouteGraph graph = builder.build(WATER, List.of(inactiveZone("Old", 1, 1.5, 3, 2.5)));

        assertEquals(new HashSet<>(CORNERS), new HashSet<>(graph.getNodes()));
        assertTrue(graph.neighbors(p(0, 0)).contains(p(4, 4)));
    }

    @Test
    void waterCornersInsideAZoneAndMarginCornersOnLandAreNoNodes() {
        // Covers the south-west corner of the west basin and reaches over land.
        RouteGraph graph = builder.build(WATER, List.of(zone("Corner", -1, -1, 1, 1)));

        assertFalse(graph.getNodes().contains(p(0, 0)));
        assertTrue(graph.getNodes().stream().allMatch(n -> n.getLat() >= 0 && n.getLng() >= 0), "no node on land");
        assertTrue(containsNear(graph, p(1 + RouteGraphBuilder.DEFAULT_ZONE_MARGIN_DEG, 1 + RouteGraphBuilder.DEFAULT_ZONE_MARGIN_DEG)));
    }

    @Test
    void distanceIsTheGreatCircleDistanceInNauticalMiles() {
        RouteGraph graph = builder.build(WATER, List.of());

        assertEquals(60.0, graph.distance(p(0, 0), p(1, 0)), 0.1, "one degree of latitude is about 60 NM");
        assertEquals(p(0, 0).distanceNmTo(p(4, 4)), graph.distance(p(0, 0), p(4, 4)), 1e-12);
    }

    @Test
    void anUnknownNodeHasNoNeighbours() {
        assertTrue(builder.build(WATER, List.of()).neighbors(p(3, 3)).isEmpty());
    }

    @Test
    void withPointsJoinsNewPointsToTheNodesTheyCanSee() {
        RouteGraph graph = builder.build(WATER, List.of()).withPoints(p(2, 1), p(2, 9));

        assertTrue(graph.neighbors(p(2, 1)).contains(p(2, 9)), "straight through the corridor");
        assertTrue(graph.neighbors(p(2, 9)).contains(p(2, 1)));
        assertTrue(graph.neighbors(p(0, 0)).contains(p(2, 1)));
        assertFalse(graph.neighbors(p(2, 1)).contains(p(4, 10)));
        assertEquals(CORNERS.size() + 2, graph.getNodes().size());
    }

    @Test
    void theMarginMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new RouteGraphBuilder(0));
        assertThrows(IllegalArgumentException.class, () -> new RouteGraphBuilder(-1));
        assertThrows(IllegalArgumentException.class, () -> new RouteGraphBuilder(Double.NaN));
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> builder.build(null, List.of()));
        assertThrows(NullPointerException.class, () -> builder.build(WATER, null));
    }

    private static boolean containsNear(RouteGraph graph, GeoPoint expected) {
        return graph.getNodes().stream()
                .anyMatch(n -> Math.abs(n.getLat() - expected.getLat()) < 1e-9 && Math.abs(n.getLng() - expected.getLng()) < 1e-9);
    }
}
