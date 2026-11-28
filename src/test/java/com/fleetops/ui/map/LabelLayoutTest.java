package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.LabelLayout.Candidate;
import com.fleetops.ui.map.MapLabel.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Which names the map shows at which zoom, so they do not overlap or clutter. */
@Tag("unit")
class LabelLayoutTest {

    private static final Box SCREEN = new Box(0, 0, 800, 600);
    private static final double ZOOMED_OUT = 50;
    private static final double ZOOMED_IN = 400;

    private static Candidate<String> at(String key, Kind kind, double x, double y) {
        return new Candidate<>(key, kind, Box.centred(x, y, 80, 16), false);
    }

    private static List<String> keys(List<Candidate<String>> chosen) {
        return chosen.stream().map(Candidate::key).toList();
    }

    @Test
    void namesFarApartAreAllShown() {
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("IRAN", Kind.COUNTRY, 100, 100),
                at("OMAN", Kind.COUNTRY, 600, 500)), List.of(), ZOOMED_OUT, SCREEN);
        assertEquals(List.of("IRAN", "OMAN"), keys(chosen));
    }

    @Test
    void overlappingNameOfLowerPriorityIsLeftOut() {
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("BAHRAIN", Kind.COUNTRY, 300, 300),
                at("Persian Gulf", Kind.SEA, 320, 305)), List.of(), ZOOMED_OUT, SCREEN);
        assertEquals(List.of("Persian Gulf"), keys(chosen));
    }

    @Test
    void equalPriorityKeepsTheFirstOne() {
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("first", Kind.COUNTRY, 300, 300),
                at("second", Kind.COUNTRY, 310, 300)), List.of(), ZOOMED_OUT, SCREEN);
        assertEquals(List.of("first"), keys(chosen));
    }

    @Test
    void straitPortAndVesselNamesAppearOnlyWhenZoomedIn() {
        List<Candidate<String>> candidates = List.of(at("Strait", Kind.STRAIT, 100, 100),
                at("Muscat", Kind.PORT, 300, 200), at("MV-1", Kind.VESSEL, 500, 300),
                at("IRAN", Kind.COUNTRY, 700, 500));

        assertEquals(List.of("IRAN"), keys(LabelLayout.choose(candidates, List.of(), ZOOMED_OUT, SCREEN)));
        assertEquals(List.of("Strait", "Muscat", "IRAN", "MV-1"),
                keys(LabelLayout.choose(candidates, List.of(), ZOOMED_IN, SCREEN)));
    }

    @Test
    void forcedNameIsShownWhateverTheZoomAndGoesFirst() {
        Candidate<String> selected = new Candidate<>("MV-9", Kind.VESSEL, Box.centred(300, 300, 60, 16), true);
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("Persian Gulf", Kind.SEA, 300, 300), selected),
                List.of(), ZOOMED_OUT, SCREEN);
        assertEquals(List.of("MV-9"), keys(chosen));
    }

    @Test
    void namesDoNotCoverObstacles() {
        Box vesselMarker = Box.centred(300, 300, 16, 16);
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("QATAR", Kind.COUNTRY, 300, 300)),
                List.of(vesselMarker), ZOOMED_OUT, SCREEN);
        assertTrue(chosen.isEmpty());
    }

    @Test
    void namesOutsideTheDrawingAreaAreLeftOut() {
        List<Candidate<String>> chosen = LabelLayout.choose(List.of(at("far", Kind.COUNTRY, -500, 100),
                at("edge", Kind.COUNTRY, 790, 100)), List.of(), ZOOMED_OUT, SCREEN);
        assertEquals(List.of("edge"), keys(chosen));
    }

    @Test
    void crowdedZoomedOutMapShowsFewerNamesThanZoomedIn() {
        List<Candidate<String>> crowded = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            crowded.add(at("MV-" + i, Kind.VESSEL, 300 + i * 12, 300 + i * 4));
        }
        List<Candidate<String>> spread = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            spread.add(at("MV-" + i, Kind.VESSEL, 60 + (i % 5) * 150, 80 + (i / 5) * 150));
        }
        int whenCrowded = LabelLayout.choose(crowded, List.of(), ZOOMED_IN, SCREEN).size();
        int whenSpread = LabelLayout.choose(spread, List.of(), ZOOMED_IN, SCREEN).size();
        assertTrue(whenCrowded < 5, "crowded names are thinned out, got " + whenCrowded);
        assertEquals(15, whenSpread);
    }

    @Test
    void boxGeometry() {
        Box a = new Box(0, 0, 10, 10);
        assertTrue(a.intersects(new Box(9, 9, 5, 5)));
        assertFalse(a.intersects(new Box(10, 0, 5, 5)), "touching edges do not overlap");
        assertEquals(new Box(-2, -2, 14, 14), a.grow(2));
        assertEquals(new Box(5, 15, 10, 10), Box.centred(10, 20, 10, 10));
    }

    // --- names that are never dropped (port names) ---------------------------------------------------------

    private static LabelLayout.Alternatives<String> port(String name, Box... options) {
        return new LabelLayout.Alternatives<>(name, MapLabel.Kind.PORT, List.of(options));
    }

    @Test
    void aPortNameTakesItsFirstPlaceWhenFree() {
        Box first = new Box(100, 100, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeAlways(List.of(port("Doha", first, new Box(100, 120, 60, 12))),
                List.of(), new Box(0, 0, 800, 600));

        assertEquals(first, placed.get(0).box());
    }

    @Test
    void aPortNameMovesToAnotherPlaceInsteadOfBeingDropped() {
        Box blocked = new Box(100, 100, 60, 12);
        Box free = new Box(100, 130, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeAlways(List.of(port("Doha", blocked, free)),
                List.of(new Box(95, 95, 80, 25)), new Box(0, 0, 800, 600));

        assertEquals(1, placed.size());
        assertEquals(free, placed.get(0).box());
    }

    @Test
    void twoPortNamesWantingTheSameSpotAreBothKeptAndDoNotOverlap() {
        Box wish = new Box(100, 100, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeAlways(List.of(port("A", wish, new Box(100, 120, 60, 12)),
                port("B", wish, new Box(100, 140, 60, 12))), List.of(), new Box(0, 0, 800, 600));

        assertEquals(2, placed.size());
        assertFalse(placed.get(0).box().intersects(placed.get(1).box()));
    }

    @Test
    void aPortNameWithNoFreePlaceIsStillDrawnAtTheLeastCoveredOne() {
        Box covered = new Box(100, 100, 60, 12);
        Box lessCovered = new Box(100, 200, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeAlways(List.of(port("Doha", covered, lessCovered)),
                List.of(new Box(90, 90, 100, 40), new Box(90, 195, 20, 40)), new Box(0, 0, 800, 600));

        assertEquals(1, placed.size());
        assertEquals(lessCovered, placed.get(0).box());
    }

    @Test
    void aPortNameStaysInsideTheScreenWhenAnotherPlaceIsFree() {
        Box offScreen = new Box(-30, 100, 60, 12);
        Box inside = new Box(10, 100, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeAlways(List.of(port("Doha", offScreen, inside)), List.of(),
                new Box(0, 0, 800, 600));

        assertEquals(inside, placed.get(0).box());
    }

    // --- declutter of port names when zoomed out ------------------------------------------------------

    @Test
    void portNamesAreDeclutteredBeyondAHundredMileScaleBar() {
        assertFalse(LabelLayout.declutterPortNames(50));
        assertFalse(LabelLayout.declutterPortNames(LabelLayout.PORT_DECLUTTER_BAR_NM));
        assertTrue(LabelLayout.declutterPortNames(200));
    }

    @Test
    void whenDeclutteredAPortNameThatWouldCollideIsLeftOut() {
        Box wish = new Box(100, 100, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeIfFree(List.of(port("A", wish),
                port("B", new Box(110, 104, 60, 12)), port("C", new Box(300, 100, 60, 12))), List.of(),
                new Box(0, 0, 800, 600));

        assertEquals(List.of("A", "C"), placed.stream().map(Candidate::key).toList(), "B would cover A");
        assertEquals(wish, placed.get(0).box());
    }

    @Test
    void whenDeclutteredANameStillMovesToAFreeAlternativeAndAvoidsObstaclesAndTheEdge() {
        Box blocked = new Box(100, 100, 60, 12);
        Box free = new Box(100, 130, 60, 12);

        List<Candidate<String>> placed = LabelLayout.placeIfFree(List.of(port("Doha", blocked, free),
                port("Edge", new Box(790, 10, 60, 12)), port("Hidden", new Box(400, 400, 60, 12))),
                List.of(new Box(95, 95, 80, 25), new Box(390, 390, 100, 40)), new Box(0, 0, 800, 600));

        assertEquals(1, placed.size(), "the name past the edge and the one under an obstacle are left out");
        assertEquals(free, placed.get(0).box());
    }
}
