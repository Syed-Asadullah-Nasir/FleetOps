package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.exception.ValidationException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PolygonValidatorTest {

    private static GeoPoint p(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    private static final List<GeoPoint> SQUARE = List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 0));

    private static List<GeoPoint> closed(List<GeoPoint> open) {
        List<GeoPoint> ring = new ArrayList<>(open);
        ring.add(open.get(0));
        return ring;
    }

    private static List<GeoPoint> fromFile(String path) throws IOException {
        JsonNode water = new ObjectMapper().readTree(new File(path)).get("navigableWater");
        List<GeoPoint> points = new ArrayList<>();
        water.forEach(pair -> points.add(new GeoPoint(pair.get(0).asDouble(), pair.get(1).asDouble())));
        return points;
    }

    @Test
    void aSquareIsValidClosedOrOpen() {
        assertTrue(PolygonValidator.findProblems(closed(SQUARE), true).isEmpty());
        assertTrue(PolygonValidator.findProblems(SQUARE, false).isEmpty());
        assertTrue(PolygonValidator.findProblems(closed(SQUARE), false).isEmpty());
    }

    @Test
    void anOpenRingIsRejectedWhenItMustBeClosed() {
        List<String> problems = PolygonValidator.findProblems(SQUARE, true);

        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("not closed"), problems.get(0));
        assertTrue(problems.get(0).contains("[2.00, 0.00]"), problems.get(0));
    }

    @Test
    void fewerThanThreeDifferentPointsAreRejected() {
        assertTrue(PolygonValidator.findProblems(List.of(), true).get(0).contains("no points"));
        List<String> two = PolygonValidator.findProblems(List.of(p(0, 0), p(1, 1), p(0, 0)), true);
        List<String> repeated = PolygonValidator.findProblems(List.of(p(0, 0), p(1, 1), p(1, 1)), false);

        assertTrue(two.get(two.size() - 1).contains("at least 3 different points but has 2"), two.toString());
        assertTrue(repeated.get(0).contains("but has 2"), repeated.toString());
    }

    @Test
    void aPointRepeatedRightAfterItselfIsHarmless() {
        List<GeoPoint> withRepeat = List.of(p(0, 0), p(0, 2), p(0, 2), p(2, 2), p(2, 0), p(0, 0));

        assertTrue(PolygonValidator.findProblems(withRepeat, true).isEmpty());
    }

    @Test
    void threePointsInAStraightLineGoingOnAreNotASpike() {
        List<GeoPoint> straight = List.of(p(0, 0), p(0, 1), p(0, 2), p(2, 2), p(2, 0));

        assertTrue(PolygonValidator.findProblems(straight, false).isEmpty());
    }

    @Test
    void aBowTieIsReportedWithPointNumbersAndTheCrossingPoint() {
        List<GeoPoint> bowTie = List.of(p(0, 0), p(0, 2), p(2, 0), p(2, 2), p(0, 0));

        List<String> problems = PolygonValidator.findProblems(bowTie, true);

        assertEquals(1, problems.size(), problems.toString());
        String message = problems.get(0);
        assertTrue(message.contains("point 2 [0.00, 2.00]"), message);
        assertTrue(message.contains("point 4 [2.00, 2.00]"), message);
        assertTrue(message.contains(" crosses "), message);
        assertTrue(message.contains("near [1.00, 1.00]"), message);
    }

    @Test
    void aSpikeIsReportedAtItsTip() {
        // Out from (2,2) to (2,4) and straight back to (2,3).
        List<GeoPoint> spiky = List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 4), p(2, 3), p(4, 3), p(4, 0));

        List<String> problems = PolygonValidator.findProblems(spiky, false);

        assertTrue(problems.stream().anyMatch(m -> m.contains("degenerate spike at point 4 [2.00, 4.00]")),
                problems.toString());
    }

    @Test
    void theTasFleetFileHasTheSpikeAndTheHormuzCrossing() throws IOException {
        List<String> problems = PolygonValidator.findProblems(fromFile("data/fleet.json"), true);

        assertTrue(problems.stream().anyMatch(m -> m.contains("degenerate spike at point 13 [22.00, 60.00]")),
                problems.toString());
        assertTrue(problems.stream().anyMatch(m -> m.contains("point 18 [26.45, 56.45]") && m.contains(" crosses ")
                && m.contains("point 8 [26.50, 56.40]")), problems.toString());
        assertTrue(problems.stream().noneMatch(m -> m.contains("not closed")), problems.toString());
    }

    @Test
    void theAdjustedFleetFileIsValid() throws IOException {
        List<String> problems = PolygonValidator.findProblems(fromFile("data/fleet_adjusted.json"), true);

        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test
    void validateThrowsWithEveryProblemListed() {
        List<GeoPoint> bowTie = List.of(p(0, 0), p(0, 2), p(2, 0), p(2, 2));

        ValidationException e = assertThrows(ValidationException.class,
                () -> PolygonValidator.validate(bowTie, true, "navigableWater"));

        assertEquals("navigableWater", e.getField());
        assertTrue(e.getMessage().startsWith("The polygon is not valid:"), e.getMessage());
        assertTrue(e.getMessage().contains("not closed"), e.getMessage());
        assertTrue(e.getMessage().contains("cross"), e.getMessage());
    }

    @Test
    void validateAcceptsAValidPolygon() {
        PolygonValidator.validate(SQUARE, false, "vertices");
    }

    @Test
    void longCoordinatesKeepUpToSixDecimals() {
        List<GeoPoint> bowTie = List.of(p(0, 0), p(0, 2.123456), p(2, 0), p(2, 2.123456));

        String message = PolygonValidator.findProblems(bowTie, false).get(0);

        assertTrue(message.contains("[0.00, 2.123456]"), message);
    }

    @Test
    void nullInputIsRejected() {
        assertThrows(NullPointerException.class, () -> PolygonValidator.findProblems(null, true));
        List<GeoPoint> withNull = new ArrayList<>(SQUARE);
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> PolygonValidator.findProblems(withNull, false));
    }
}
