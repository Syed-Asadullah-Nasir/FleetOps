package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.map.LabelLayout.Box;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The layout of the zone label chips (FR-22): no overlaps, always inside the map, never dropped. */
@Tag("unit")
class ChipLayoutTest {

    private static final Box AREA = new Box(10, 50, 780, 440);

    private static void assertNoOverlaps(List<Box> placed, List<Box> fixed) {
        for (int i = 0; i < placed.size(); i++) {
            for (Box other : fixed) {
                assertFalse(placed.get(i).intersects(other), "chip " + i + " covers a fixed box: " + placed.get(i));
            }
            for (int j = i + 1; j < placed.size(); j++) {
                assertFalse(placed.get(i).intersects(placed.get(j)), "chips " + i + " and " + j + " overlap");
            }
        }
    }

    private static void assertInside(List<Box> placed) {
        for (Box box : placed) {
            assertTrue(box.x() >= AREA.x() && box.y() >= AREA.y() && box.x() + box.width() <= AREA.x() + AREA.width()
                    && box.y() + box.height() <= AREA.y() + AREA.height(), "outside the map: " + box);
        }
    }

    @Test
    void aChipWithFreeSpaceStaysWhereItWanted() {
        List<Box> placed = ChipLayout.place(List.of(new Box(300, 200, 120, 20)), List.of(), AREA);

        assertEquals(new Box(300, 200, 120, 20), placed.get(0));
    }

    @Test
    void twoChipsWantingTheSameSpotAreStackedNotOverlapped() {
        Box hormuz = new Box(300, 100, 130, 20);
        Box oman = new Box(310, 104, 115, 20);

        List<Box> placed = ChipLayout.place(List.of(hormuz, oman), List.of(), AREA);

        assertNoOverlaps(placed, List.of());
        assertEquals(hormuz, placed.get(0), "the first chip keeps its place");
        assertInside(placed);
    }

    @Test
    void aChipIsKeptInsideTheMapAtEveryEdge() {
        List<Box> placed = ChipLayout.place(List.of(new Box(-40, 0, 100, 20), new Box(760, 480, 100, 20),
                new Box(400, 1000, 100, 20)), List.of(), AREA);

        assertInside(placed);
    }

    @Test
    void chipsAvoidTheLegendReadoutScaleBarAndNorthArrow() {
        Box legend = new Box(10, 340, 190, 140);
        Box readout = new Box(210, 460, 186, 24);
        Box scaleAndArrow = new Box(620, 370, 170, 120);
        List<Box> fixed = List.of(legend, readout, scaleAndArrow);
        List<Box> wishes = List.of(new Box(50, 400, 130, 20), new Box(220, 462, 130, 20), new Box(650, 420, 130, 20),
                new Box(640, 380, 130, 20), new Box(60, 360, 130, 20));

        List<Box> placed = ChipLayout.place(wishes, fixed, AREA);

        assertNoOverlaps(placed, fixed);
        assertInside(placed);
    }

    @Test
    void everyChipIsKeptEvenWhenManyShareOneSpot() {
        List<Box> wishes = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            wishes.add(new Box(300, 200, 140, 20));
        }

        List<Box> placed = ChipLayout.place(wishes, List.of(), AREA);

        assertEquals(12, placed.size());
        assertNoOverlaps(placed, List.of());
        assertInside(placed);
    }

    @Test
    void whenThereIsNoFreeSpotTheChipStillGetsPlacedInsideTheMap() {
        Box everything = new Box(AREA.x(), AREA.y(), AREA.width(), AREA.height());

        List<Box> placed = ChipLayout.place(List.of(new Box(300, 200, 100, 20)), List.of(everything), AREA);

        assertEquals(1, placed.size());
        assertInside(placed);
    }
}
