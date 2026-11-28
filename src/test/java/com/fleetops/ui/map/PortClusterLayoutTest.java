package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.PortClusterLayout.Cluster;
import com.fleetops.ui.map.PortClusterLayout.Slot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The layout of the vessels at one port: ring, "+N" chip, selection, names and the collapsed chip. */
@Tag("unit")
class PortClusterLayoutTest {

    private static final Box SCREEN = new Box(0, 0, 1000, 700);
    private static final double[] CHIP = {40, 20};
    private static final double[] PORT_CHIP = {44, 22};

    private static List<Integer> ids(int count) {
        List<Integer> ids = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            ids.add(i);
        }
        return ids;
    }

    private static Cluster layout(int count, Integer selected, List<Box> obstacles, boolean ringMode) {
        return PortClusterLayout.layout(500, 350, ids(count), selected, SCREEN, obstacles, ringMode, CHIP, PORT_CHIP);
    }

    private static Cluster layout(int count) {
        return layout(count, null, List.of(), true);
    }

    private static void assertMarkersDoNotTouch(Cluster cluster) {
        List<Slot> slots = cluster.slots();
        for (int i = 0; i < slots.size(); i++) {
            for (int j = i + 1; j < slots.size(); j++) {
                double d = Math.hypot(slots.get(i).x() - slots.get(j).x(), slots.get(i).y() - slots.get(j).y());
                assertTrue(d >= PortClusterLayout.FOOTPRINT_PX, "markers " + i + " and " + j + " are " + d + " px apart");
            }
        }
        if (cluster.overflowChip() != null) {
            for (Slot slot : slots) {
                assertFalse(Box.centred(slot.x(), slot.y(), PortClusterLayout.FOOTPRINT_PX, PortClusterLayout.FOOTPRINT_PX)
                        .intersects(cluster.overflowChip()), "the chip covers a marker");
            }
        }
    }

    private static void assertInsideScreen(Cluster cluster) {
        for (Slot slot : cluster.slots()) {
            Box box = Box.centred(slot.x(), slot.y(), PortClusterLayout.FOOTPRINT_PX, PortClusterLayout.FOOTPRINT_PX);
            assertTrue(box.x() >= 0 && box.y() >= 0 && box.x() + box.width() <= SCREEN.width()
                    && box.y() + box.height() <= SCREEN.height(), "outside the map: " + box);
        }
    }

    @Test
    void noVesselsLeavesNothingToDraw() {
        Cluster cluster = layout(0);

        assertTrue(cluster.slots().isEmpty());
        assertNull(cluster.overflowChip());
        assertFalse(cluster.ring());
    }

    @Test
    void inRingModeOneVesselStandsNextToThePortNotOnIt() {
        Cluster cluster = layout(1);

        assertEquals(1, cluster.slots().size());
        assertEquals(500, cluster.slots().get(0).x(), 1e-6);
        assertEquals(350 - PortClusterLayout.RADIUS_PX, cluster.slots().get(0).y(), 1e-6, "above the square");
        assertTrue(cluster.slots().get(0).named());
        assertTrue(cluster.ring());
    }

    @Test
    void inTileModeAnyNumberOfVesselsIsOneTileAndNoMarker() {
        for (int count : new int[] {1, 2, 10, 40}) {
            Cluster cluster = layout(count, null, List.of(), false);

            assertTrue(cluster.collapsed(), count + " vessels");
            assertTrue(cluster.slots().isEmpty(), "no vessel marker in tile mode");
            assertEquals(count, cluster.hidden());
            assertNotNull(cluster.portChip());
            assertTrue(cluster.portChip().x() >= 500 + PortClusterLayout.TILE_GAP_PX - 1e-9, "beside the square");
        }
    }

    @Test
    void aTileNearTheRightEdgeGoesToTheLeftOfThePort() {
        Cluster cluster = PortClusterLayout.layout(990, 350, ids(3), null, SCREEN, List.of(), false, CHIP, PORT_CHIP);

        assertTrue(cluster.portChip().x() + cluster.portChip().width() <= 990);
    }

    @Test
    void aPortOffTheScreenDrawsNothing() {
        for (double[] at : new double[][] {{-50, 350}, {1050, 350}, {500, -40}, {500, 760}}) {
            for (boolean ring : new boolean[] {true, false}) {
                Cluster cluster = PortClusterLayout.layout(at[0], at[1], ids(10), 3, SCREEN, List.of(), ring, CHIP, PORT_CHIP);

                assertFalse(cluster.visible());
                assertTrue(cluster.slots().isEmpty());
                assertNull(cluster.overflowChip());
                assertNull(cluster.portChip());
            }
        }
    }

    @Test
    void aVisiblePortAtTheEdgeMovesItsRingInwardByAtMostOneRadius() {
        Cluster cluster = PortClusterLayout.layout(2, 2, ids(6), null, SCREEN, List.of(), true, CHIP, PORT_CHIP);

        assertTrue(cluster.visible());
        double cx = cluster.slots().stream().mapToDouble(Slot::x).average().orElseThrow();
        double cy = cluster.slots().stream().mapToDouble(Slot::y).average().orElseThrow();
        assertTrue(Math.abs(cx - 2) <= PortClusterLayout.RADIUS_PX + 1e-6, "moved " + (cx - 2) + " px");
        assertTrue(Math.abs(cy - 2) <= PortClusterLayout.RADIUS_PX + 1e-6, "moved " + (cy - 2) + " px");
    }

    @Test
    void twoVesselsStandOnARingStartingAtTheTop() {
        Cluster cluster = layout(2);

        assertTrue(cluster.ring());
        Slot first = cluster.slots().get(0);
        assertEquals(500, first.x(), 1e-6, "straight above the port");
        assertEquals(350 - PortClusterLayout.RADIUS_PX, first.y(), 1e-6);
        Slot second = cluster.slots().get(1);
        assertEquals(350 + PortClusterLayout.RADIUS_PX, second.y(), 1e-6, "opposite, at the bottom");
    }

    @Test
    void sixVesselsFillTheRingClockwiseFromTheTopWithoutAChip() {
        Cluster cluster = layout(6);

        assertEquals(6, cluster.slots().size());
        assertNull(cluster.overflowChip());
        assertEquals(0, cluster.hidden());
        assertEquals(500, cluster.slots().get(0).x(), 1e-6);
        assertTrue(cluster.slots().get(1).x() > 500, "the second goes to the right: clockwise");
        for (Slot slot : cluster.slots()) {
            assertEquals(PortClusterLayout.RADIUS_PX, Math.hypot(slot.x() - 500, slot.y() - 350), 1e-6);
        }
        assertMarkersDoNotTouch(cluster);
        assertInsideScreen(cluster);
    }

    @Test
    void sevenVesselsShowSixAndOnePlusOneChipOnTheRing() {
        Cluster cluster = layout(7);

        assertEquals(6, cluster.slots().size());
        assertNotNull(cluster.overflowChip());
        assertEquals(1, cluster.hidden());
        assertEquals(List.of(1, 2, 3, 4, 5, 6), cluster.slots().stream().map(Slot::vesselId).toList(), "newest first");
        assertMarkersDoNotTouch(cluster);
        assertInsideScreen(cluster);
    }

    @Test
    void fortyVesselsStillShowSixAndAChipThatCountsThirtyFour() {
        Cluster cluster = layout(40);

        assertEquals(6, cluster.slots().size());
        assertEquals(34, cluster.hidden());
        assertNotNull(cluster.overflowChip());
        assertMarkersDoNotTouch(cluster);
        assertInsideScreen(cluster);
    }

    @Test
    void onlyTheFirstThreeVesselsAreNamed() {
        Cluster cluster = layout(10);

        assertEquals(List.of(true, true, true, false, false, false), cluster.slots().stream().map(Slot::named).toList());
    }

    @Test
    void aSelectedVesselInTheOverflowTakesThePlaceOfTheOldestOnTheRingAndIsNamed() {
        Cluster cluster = layout(10, 9, List.of(), true);

        List<Integer> shown = cluster.slots().stream().map(Slot::vesselId).toList();
        assertEquals(List.of(1, 2, 3, 4, 5, 9), shown);
        assertTrue(cluster.slots().get(5).named());
        assertEquals(4, cluster.hidden(), "ten vessels, six drawn");
    }

    @Test
    void aSelectedVesselThatIsAlreadyOnTheRingChangesNothing() {
        Cluster plain = layout(10);
        Cluster selected = layout(10, 2, List.of(), true);

        assertEquals(plain.slots().stream().map(Slot::vesselId).toList(), selected.slots().stream().map(Slot::vesselId).toList());
    }

    @Test
    void theRingTurnsAwayFromTheEdgeOfTheMap() {
        Cluster cluster = PortClusterLayout.layout(500, 20, ids(7), null, SCREEN, List.of(), true, CHIP, PORT_CHIP);

        assertInsideScreen(cluster);
        assertMarkersDoNotTouch(cluster);
        assertNotNull(cluster.overflowChip());
        assertTrue(cluster.overflowChip().y() >= 0);
    }

    @Test
    void theRingTurnsAwayFromAnOverlay() {
        Box legend = new Box(500, 300, 60, 20);

        Cluster cluster = layout(3, null, List.of(legend), true);

        for (Slot slot : cluster.slots()) {
            assertFalse(Box.centred(slot.x(), slot.y(), PortClusterLayout.FOOTPRINT_PX, PortClusterLayout.FOOTPRINT_PX)
                    .intersects(legend), "a marker covers the overlay");
        }
    }

    @Test
    void layingOutFortyVesselsIsFast() {
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            layout(40, 33, List.of(new Box(430, 250, 140, 70)), true);
        }
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(millis < 1000, "1000 layouts took " + millis + " ms");
    }
}
