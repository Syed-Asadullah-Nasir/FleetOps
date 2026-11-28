package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.ZoneLabelLayout.Label;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tests where a restricted area's name goes inside the area, how large it is, and when it is left out. */
@Tag("unit")
class ZoneLabelLayoutTest {

    /** About the width of "Hormuz Red Zone" per point in an italic font. */
    private static final double WIDTH_PER_POINT = 7.5;
    private static final double HEIGHT_PER_POINT = 1.2;
    private static final Box SCREEN = new Box(0, 0, 1000, 800);

    private static List<double[]> rectangle(double x, double y, double w, double h) {
        return List.of(new double[] {x, y}, new double[] {x + w, y}, new double[] {x + w, y + h},
                new double[] {x, y + h});
    }

    private static Optional<Label> place(List<double[]> corners) {
        return ZoneLabelLayout.place(corners, WIDTH_PER_POINT, HEIGHT_PER_POINT, SCREEN);
    }

    @Test
    void aLargeAreaGetsTheLargestFontInItsMiddle() {
        Label label = place(rectangle(100, 100, 600, 300)).orElseThrow();

        assertEquals(ZoneLabelLayout.MAX_FONT, label.fontSize());
        assertEquals(400, label.x(), 1e-6);
        assertEquals(250, label.y(), 15);
    }

    @Test
    void theFontShrinksWithTheAreaButStaysWithinTheLimits() {
        float wide = place(rectangle(100, 100, 400, 100)).orElseThrow().fontSize();
        float medium = place(rectangle(100, 100, 120, 100)).orElseThrow().fontSize();

        assertEquals(ZoneLabelLayout.MAX_FONT, wide);
        assertTrue(medium < wide, "a narrower area gets a smaller font");
        assertTrue(medium >= ZoneLabelLayout.MIN_FONT);
        assertTrue(WIDTH_PER_POINT * medium <= 120 * ZoneLabelLayout.FILL + 1e-6, "the text fits with its margin");
    }

    @Test
    void anAreaTooSmallOnTheScreenGetsNoLabel() {
        // At the smallest font the text needs 8 * 7.5 / 0.85 = 71 px of width.
        assertTrue(place(rectangle(100, 100, 68, 100)).isEmpty());
        // Wide enough but too low for the text.
        assertTrue(place(rectangle(100, 100, 400, 8)).isEmpty());
        assertTrue(place(List.of(new double[] {0, 0}, new double[] {1, 1})).isEmpty());
    }

    @Test
    void theLabelOfAConcaveAreaIsInsideTheArea() {
        // An L: a tall bar on the left and a wide foot at the bottom; the middle of its bounds is outside it.
        List<double[]> l = List.of(new double[] {100, 100}, new double[] {160, 100}, new double[] {160, 400},
                new double[] {600, 400}, new double[] {600, 480}, new double[] {100, 480});
        Label label = place(l).orElseThrow();

        assertTrue(label.box().y() >= 400 - 1e-6 && label.box().y() + label.box().height() <= 480 + 1e-6,
                "the label is in the foot, the only part wide enough");
        assertTrue(label.box().x() >= 100 && label.box().x() + label.box().width() <= 600);
    }

    @Test
    void theLabelOfAnAreaPartlyOffTheScreenIsOnTheScreen() {
        Label label = place(rectangle(-500, 300, 800, 200)).orElseThrow();

        assertTrue(label.box().x() >= 0, "not cut off at the left edge");
        assertTrue(label.box().x() + label.box().width() <= 300);
        assertTrue(place(rectangle(-900, 300, 860, 200)).isEmpty(), "an area off the screen gets no label");
    }

    @Test
    void theStretchesOfALineFollowTheEvenOddRule() {
        // A U shape: a line through its arms meets it twice.
        List<double[]> u = List.of(new double[] {0, 0}, new double[] {30, 0}, new double[] {30, 70},
                new double[] {70, 70}, new double[] {70, 0}, new double[] {100, 0}, new double[] {100, 100},
                new double[] {0, 100});
        List<double[]> stretches = ZoneLabelLayout.intervals(u, 50, SCREEN);

        assertEquals(2, stretches.size());
        assertEquals(0, stretches.get(0)[0], 1e-9);
        assertEquals(30, stretches.get(0)[1], 1e-9);
        assertEquals(70, stretches.get(1)[0], 1e-9);
        assertEquals(1, ZoneLabelLayout.intervals(u, 85, SCREEN).size());
    }

    @Test
    void zoneNamesAreShownUpToAHundredMileScaleBar() {
        assertTrue(ZoneLabelLayout.showNames(50));
        assertTrue(ZoneLabelLayout.showNames(100));
        assertFalse(ZoneLabelLayout.showNames(101));
        assertEquals(100, ZoneLabelLayout.MAX_BAR_NM, 1e-9);
    }

    @Test
    void anAreaTooSmallForItsNameGetsItCentredInTheSmallFixedFont() {
        Label label = ZoneLabelLayout.placeOrCentre(rectangle(100, 100, 40, 20), WIDTH_PER_POINT, HEIGHT_PER_POINT, SCREEN)
                .orElseThrow();

        assertFalse(label.inside());
        assertEquals(ZoneLabelLayout.FALLBACK_FONT, label.fontSize());
        assertEquals(120, label.x(), 1e-9);
        assertEquals(110, label.y(), 1e-9);
        assertTrue(label.box().width() > 40, "the text reaches past the edge of the area");
    }

    @Test
    void anAreaWideEnoughKeepsItsNameInside() {
        Label label = ZoneLabelLayout.placeOrCentre(rectangle(100, 100, 600, 300), WIDTH_PER_POINT, HEIGHT_PER_POINT, SCREEN)
                .orElseThrow();

        assertTrue(label.inside());
        assertEquals(ZoneLabelLayout.MAX_FONT, label.fontSize());
    }

    @Test
    void aSmallAreaOffTheScreenGetsNoName() {
        assertTrue(ZoneLabelLayout.placeOrCentre(rectangle(-300, 100, 40, 20), WIDTH_PER_POINT, HEIGHT_PER_POINT, SCREEN)
                .isEmpty());
    }

    @Test
    void theCentreOfATriangleIsItsCentroid() {
        double[] c = ZoneLabelLayout.centroid(List.of(new double[] {0, 0}, new double[] {30, 0}, new double[] {0, 30}));

        assertEquals(10, c[0], 1e-9);
        assertEquals(10, c[1], 1e-9);
    }
}
