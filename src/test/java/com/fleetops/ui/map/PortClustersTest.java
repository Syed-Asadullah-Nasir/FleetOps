package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.MarkerRules;
import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.PortClusters.Placement;
import com.fleetops.ui.map.PortClusters.PortCluster;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Grouping the vessels at ports: order, positions, selection and the chip border colour. */
@Tag("unit")
class PortClustersTest {

    private static final PortMark BANDAR = new PortMark(1, "BND-1", "Bandar Abbas", new GeoPoint(26.5, 56.0));
    private static final PortMark MUSCAT = new PortMark(2, "MCT-1", "Muscat", new GeoPoint(23.6, 58.6));
    private static final double[] CHIP = {40, 20};
    private static final double[] PORT_CHIP = {44, 22};
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 11, 19, 12, 0);

    private MapViewport viewport;

    private static VesselMark at(int id, PortMark port, VesselState state, LocalDateTime updated) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, port.location(), 0, 0, 5000, VesselStatus.IDLE, state, null,
                null, null, List.of(), port, state == VesselState.LOW_FUEL, null, updated);
    }

    private static VesselMark atSea(int id) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, new GeoPoint(25.0, 54.0), 12, 90, 5000,
                VesselStatus.ON_VOYAGE, VesselState.NORMAL, null, null, null, List.of());
    }

    private Placement place(List<VesselMark> vessels, Integer selected) {
        viewport = new MapViewport();
        viewport.setSize(1000, 700);
        viewport.fitTo(MapViewport.Bounds.of(List.of(BANDAR.location(), MUSCAT.location(), new GeoPoint(22, 50),
                new GeoPoint(29, 60))), 40);
        return PortClusters.place(new MapSnapshot(List.of(), List.of(BANDAR, MUSCAT), vessels, List.of(), List.of()), viewport,
                selected, new Box(0, 0, 1000, 700), List.of(), true, CHIP, PORT_CHIP);
    }

    private static List<VesselMark> atBandar(int count) {
        List<VesselMark> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(at(i, BANDAR, VesselState.NORMAL, NOON.plusMinutes(i)));
        }
        return list;
    }

    @Test
    void vesselsAtSeaKeepTheirPositionAndAVesselAloneAtAPortStandsNextToIt() {
        VesselMark alone = at(1, MUSCAT, VesselState.NORMAL, NOON);
        Placement placement = place(List.of(alone, atSea(2)), null);

        assertEquals(1, placement.clusters().size());
        assertEquals(viewport.screenX(MUSCAT.location().lng()), placement.positions().get(1)[0], 1e-6);
        assertEquals(viewport.screenY(MUSCAT.location().lat()) - PortClusterLayout.RADIUS_PX,
                placement.positions().get(1)[1], 1e-6);
        assertEquals(viewport.screenY(25.0), placement.positions().get(2)[1], 1e-9);
    }

    @Test
    void inTileModeNoDockedVesselIsDrawnNotEvenTheSelectedOne() {
        viewport = new MapViewport();
        viewport.setSize(1000, 700);
        viewport.fitTo(MapViewport.Bounds.of(List.of(new GeoPoint(22, 50), new GeoPoint(29, 60))), 40);
        List<VesselMark> vessels = new ArrayList<>(atBandar(3));
        vessels.add(at(9, MUSCAT, VesselState.NORMAL, NOON));
        vessels.add(atSea(20));

        Placement placement = PortClusters.place(new MapSnapshot(List.of(), List.of(BANDAR, MUSCAT), vessels, List.of(),
                List.of()), viewport, 2, new Box(0, 0, 1000, 700), List.of(), false, CHIP, PORT_CHIP);

        assertEquals(java.util.Set.of(20), placement.positions().keySet(), "only the vessel at sea is drawn");
        assertTrue(placement.cluster(1).layout().collapsed());
        assertTrue(placement.cluster(2).layout().collapsed(), "a single vessel is a tile too");
    }

    @Test
    void theVesselsOfAPortOffTheScreenAreNotDrawnAnywhere() {
        viewport = new MapViewport();
        viewport.setSize(1000, 700);
        viewport.fitTo(MapViewport.Bounds.of(List.of(new GeoPoint(23.0, 58.0), new GeoPoint(24.0, 59.0))), 40);

        Placement placement = PortClusters.place(new MapSnapshot(List.of(), List.of(BANDAR, MUSCAT), atBandar(5), List.of(),
                List.of()), viewport, null, new Box(0, 0, 1000, 700), List.of(), true, CHIP, PORT_CHIP);

        assertFalse(placement.cluster(1).layout().visible(), "Bandar Abbas is off the screen");
        assertTrue(placement.positions().isEmpty(), "no marker at the edge of the map");
    }

    @Test
    void theNewestArrivalComesFirstAndVesselsWithoutATimeComeLast() {
        VesselMark old = at(1, BANDAR, VesselState.NORMAL, NOON);
        VesselMark newest = at(2, BANDAR, VesselState.NORMAL, NOON.plusHours(2));
        VesselMark never = at(3, BANDAR, VesselState.NORMAL, null);
        VesselMark middle = at(4, BANDAR, VesselState.NORMAL, NOON.plusHours(1));

        Placement placement = place(List.of(old, never, newest, middle), null);

        assertEquals(List.of(2, 4, 1, 3), placement.cluster(1).vessels().stream().map(VesselMark::vesselId).toList());
    }

    @Test
    void vesselsWithoutATimeAreOrderedByIdSoTheOrderIsStable() {
        Placement placement = place(List.of(at(7, BANDAR, VesselState.NORMAL, null), at(3, BANDAR, VesselState.NORMAL, null),
                at(5, BANDAR, VesselState.NORMAL, null)), null);

        assertEquals(List.of(3, 5, 7), placement.cluster(1).vessels().stream().map(VesselMark::vesselId).toList());
    }

    @Test
    void tenVesselsAreSixOnTheRingAndFourOnlyInTheList() {
        Placement placement = place(atBandar(10), null);

        PortCluster cluster = placement.cluster(1);
        assertEquals(10, cluster.vessels().size());
        assertEquals(4, cluster.layout().hidden());
        long drawn = cluster.vessels().stream().filter(v -> placement.positions().containsKey(v.vesselId())).count();
        assertEquals(6, drawn);
    }

    @Test
    void aSelectedVesselInTheOverflowIsDrawnOnTheRing() {
        List<VesselMark> vessels = atBandar(10);
        int oldest = placeOldest(vessels);

        Placement placement = place(vessels, oldest);

        assertNotNull(placement.positions().get(oldest), "the selected vessel must be drawn");
    }

    private int placeOldest(List<VesselMark> vessels) {
        return vessels.stream().min(PortClusters.NEWEST_FIRST.reversed()).orElseThrow().vesselId();
    }

    @Test
    void theChipBorderUsesTheMostUrgentStateOfTheVesselsAtThePort() {
        List<VesselMark> vessels = List.of(at(1, BANDAR, VesselState.NORMAL, NOON), at(2, BANDAR, VesselState.LOW_FUEL, NOON),
                at(3, BANDAR, VesselState.SHELTERING, NOON), at(4, BANDAR, VesselState.HELP_REQUESTED, NOON));

        Placement placement = place(vessels, null);

        assertEquals(VesselState.HELP_REQUESTED,
                MarkerRules.mostUrgent(placement.cluster(1).vessels().stream().map(VesselMark::state).toList()));
        assertNull(placement.cluster(3));
        assertFalse(placement.positions().isEmpty());
    }

    @Test
    void fortyVesselsAtOnePortAreLaidOutQuickly() {
        List<VesselMark> vessels = atBandar(40);
        long start = System.nanoTime();
        Placement placement = null;
        for (int i = 0; i < 50; i++) {
            placement = place(vessels, 17);
        }
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(34, placement.cluster(1).layout().hidden());
        assertTrue(millis < 1500, "50 placements of 40 vessels took " + millis + " ms");
    }

    @Test
    void aVesselAtSeaThatMovedGetsItsNewPositionWhileThePortClustersStayTheSame() {
        List<VesselMark> docked = atBandar(3);
        List<VesselMark> before = new ArrayList<>(docked);
        before.add(atSea(20));
        Placement first = place(before, null);
        List<VesselMark> after = new ArrayList<>(docked);
        after.add(new VesselMark(20, "MV-20", "Vessel 20", new GeoPoint(25.5, 55.0), 12, 90, 5000, VesselStatus.ON_VOYAGE,
                VesselState.NORMAL, null, null, null, List.of()));

        Placement second = place(after, null);

        assertEquals(first.clusters(), second.clusters(), "the clusters alone cannot tell that a vessel at sea moved");
        assertTrue(first.positions().get(20)[0] != second.positions().get(20)[0], "so the new placement must be used");
    }

    @Test
    void tilesOfPortsCloseTogetherAreMovedApartKeepTheirCountsAndStayNearTheirPorts() {
        // Dammam and Manama, and Kuwait City and Bushehr: a few pixels apart at a 200 NM scale bar.
        PortMark dammam = new PortMark(3, "DMM-1", "Dammam", new GeoPoint(26.56, 50.30));
        PortMark manama = new PortMark(4, "BAH-1", "Manama", new GeoPoint(26.50, 50.55));
        PortMark kuwait = new PortMark(5, "KWT-1", "Kuwait City", new GeoPoint(29.48, 48.34));
        PortMark bushehr = new PortMark(6, "BUS-1", "Bushehr", new GeoPoint(28.83, 50.73));
        List<PortMark> ports = List.of(dammam, manama, kuwait, bushehr);
        List<VesselMark> vessels = new ArrayList<>();
        int id = 1;
        for (PortMark port : ports) {
            for (int k = 0; k <= port.portId() % 3; k++) {
                vessels.add(at(id++, port, VesselState.NORMAL, NOON.plusMinutes(id)));
            }
        }
        viewport = new MapViewport();
        viewport.setSize(700, 450);
        viewport.fitTo(MapViewport.Bounds.of(List.of(new GeoPoint(20, 44), new GeoPoint(31, 62))), 20);

        Placement placement = PortClusters.place(new MapSnapshot(List.of(), ports, vessels, List.of(), List.of()), viewport,
                null, new Box(0, 0, 700, 450), List.of(), false, CHIP, n -> new double[] {22 + 7 * String.valueOf(n).length(), 21});

        List<Box> tiles = placement.clusters().stream().map(c -> c.layout().portChip()).toList();
        assertEquals(4, tiles.size(), "no count is hidden");
        for (int i = 0; i < tiles.size(); i++) {
            for (int j = i + 1; j < tiles.size(); j++) {
                assertFalse(tiles.get(i).intersects(tiles.get(j)), "tiles " + i + " and " + j + " overlap");
            }
            PortCluster c = placement.clusters().get(i);
            for (PortMark port : ports) {
                Box square = Box.centred(viewport.screenX(port.location().lng()), viewport.screenY(port.location().lat()), 8, 8);
                assertFalse(tiles.get(i).intersects(square), c.port().name() + "'s tile covers the square of " + port.name());
            }
            double cx = tiles.get(i).x() + tiles.get(i).width() / 2;
            double cy = tiles.get(i).y() + tiles.get(i).height() / 2;
            assertTrue(Math.hypot(cx - c.x(), cy - c.y()) < 60, c.port().name() + "'s tile stays near its port");
        }
        long moved = placement.clusters().stream()
                .filter(c -> MapPainter.tileIsAway(c.x(), c.y(), c.layout().portChip())).count();
        assertTrue(moved >= 1, "at least one tile had to move and gets a line to its port");
        PortCluster kuwaitTile = placement.cluster(5);
        assertFalse(MapPainter.tileIsAway(kuwaitTile.x(), kuwaitTile.y(), kuwaitTile.layout().portChip()),
                "a tile whose place is free keeps it beside its port");
        PortCluster dammamTile = placement.cluster(3);
        assertTrue(MapPainter.tileIsAway(dammamTile.x(), dammamTile.y(), dammamTile.layout().portChip()),
                "Dammam's place beside its square covers Manama's square, so it moves");
    }

    @Test
    void aTileAloneStaysBesideItsPort() {
        viewport = new MapViewport();
        viewport.setSize(1000, 700);
        viewport.fitTo(MapViewport.Bounds.of(List.of(new GeoPoint(22, 50), new GeoPoint(29, 60))), 40);

        Placement placement = PortClusters.place(new MapSnapshot(List.of(), List.of(BANDAR, MUSCAT), atBandar(2), List.of(),
                List.of()), viewport, null, new Box(0, 0, 1000, 700), List.of(), false, CHIP, PORT_CHIP);

        Box tile = placement.cluster(1).layout().portChip();
        assertEquals(viewport.screenX(BANDAR.location().lng()) + PortClusterLayout.TILE_GAP_PX, tile.x(), 1e-9);
        assertFalse(MapPainter.tileIsAway(placement.cluster(1).x(), placement.cluster(1).y(), tile));
    }
}
