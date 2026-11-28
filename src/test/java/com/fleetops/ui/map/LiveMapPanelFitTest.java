package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import java.awt.Point;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link LiveMapPanel#fitTo}: shows some points, for example the Operator's voyage, as large as fits. */
@Tag("ui")
class LiveMapPanelFitTest {

    private LiveMapPanel panel(int width, int height) throws Exception {
        LiveMapPanel[] panel = new LiveMapPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new LiveMapPanel(MapSnapshot::empty, null);
            panel[0].setSize(width, height);
        });
        return panel[0];
    }

    @Test
    void thePointsEndUpInTheMiddleAndBothCornersAreVisible() throws Exception {
        LiveMapPanel panel = panel(800, 600);
        GeoPoint from = new GeoPoint(28.2, 50.3);
        GeoPoint to = new GeoPoint(26.5, 50.55);

        boolean[] moved = new boolean[1];
        SwingUtilities.invokeAndWait(() -> moved[0] = panel.fitTo(List.of(from, to)));

        assertTrue(moved[0]);
        GeoPoint centre = panel.toGeoPoint(new Point(400, 300));
        assertEquals((28.2 + 26.5) / 2, centre.lat(), 0.05);
        assertEquals((50.3 + 50.55) / 2, centre.lng(), 0.05);
        GeoPoint topLeft = panel.toGeoPoint(new Point(0, 0));
        GeoPoint bottomRight = panel.toGeoPoint(new Point(800, 600));
        assertTrue(topLeft.lat() > 28.2 && bottomRight.lat() < 26.5, "both ends are on screen");
    }

    @Test
    void withoutPointsOrSizeNothingMoves() throws Exception {
        LiveMapPanel sized = panel(800, 600);
        LiveMapPanel unsized = panel(0, 0);

        boolean[] moved = new boolean[2];
        SwingUtilities.invokeAndWait(() -> {
            moved[0] = sized.fitTo(List.of());
            moved[1] = unsized.fitTo(List.of(new GeoPoint(26, 55)));
        });

        assertFalse(moved[0]);
        assertFalse(moved[1]);
    }
}
