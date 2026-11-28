package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The fixed pixel sizes of the map's markers and the size of a port's count tile. */
@Tag("unit")
class MapSizesTest {

    @Test
    void aTileIsTheIconTheCountAndASmallPaddingWide() {
        double[] one = MapSizes.tileSize(7, 15);

        assertEquals(MapSizes.TILE_PAD_X_PX + MapSizes.TILE_ICON_PX + MapSizes.TILE_ICON_GAP_PX + 7 + MapSizes.TILE_PAD_X_PX,
                one[0], 1e-9);
        assertEquals(15 + 2 * MapSizes.TILE_PAD_Y_PX, one[1], 1e-9);
        assertTrue(MapSizes.TILE_PAD_X_PX >= 4 && MapSizes.TILE_PAD_X_PX <= 5, "about 4-5 px each side");
        assertEquals(3, MapSizes.TILE_PAD_Y_PX, 1e-9);
    }

    @Test
    void aTwoDigitCountMakesTheTileOnlyOneDigitWider() {
        double[] one = MapSizes.tileSize(7, 15);
        double[] two = MapSizes.tileSize(14, 15);

        assertEquals(7, two[0] - one[0], 1e-9);
        assertEquals(one[1], two[1], 1e-9);
    }

    @Test
    void theIconAndTheCountStartAfterThePadding() {
        assertEquals(100 + MapSizes.TILE_PAD_X_PX + MapSizes.TILE_ICON_PX / 2, MapSizes.tileIconCentreX(100), 1e-9);
        assertEquals(100 + MapSizes.TILE_PAD_X_PX + MapSizes.TILE_ICON_PX + MapSizes.TILE_ICON_GAP_PX,
                MapSizes.tileTextX(100), 1e-9);
    }

    @Test
    void theMarkerSizesArePixelConstants() {
        // No size takes the zoom, the scale bar or the map size; LiveMapPanelTest measures the drawn pixels at
        // 1 to 500 NM and two window sizes.
        assertEquals(8, MapSizes.PORT_SQUARE_PX, 1e-9);
        assertEquals(13, MapSizes.SELECTION_RADIUS_PX, 1e-9);
        assertEquals(9, MapSizes.BADGE_PX, 1e-9);
        assertTrue(MapSizes.MARKER_LENGTH_PX <= 20 && MapSizes.MARKER_WIDTH_PX <= 20);
    }
}
