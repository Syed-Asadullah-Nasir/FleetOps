package com.fleetops.ui.map;

/**
 * The pixel sizes of the things drawn on the live map that must look the same at every zoom and every window size:
 * the port square, the vessel marker, its badges, the selection ring and the port's count tile. They are plain
 * pixel constants; nothing here takes the zoom, the scale bar or the map's size, so nothing can grow when zooming
 * out or resizing. The display scaling of the screen (HiDPI) applies to the whole window alike. Pure (no Swing),
 * unit-tested.
 */
public final class MapSizes {

    /** Side of the black port square. */
    public static final double PORT_SQUARE_PX = 8;
    /** Length of the vessel marker from its tip to its tail. */
    public static final double MARKER_LENGTH_PX = 17;
    /** Width of the vessel marker. */
    public static final double MARKER_WIDTH_PX = 13;
    /** Side of a badge (alert, low fuel, anchor). */
    public static final double BADGE_PX = 9;
    /** Radius of the selection ring around a vessel marker. */
    public static final double SELECTION_RADIUS_PX = 13;
    /** Free space left and right of the icon and the count inside a port's tile. */
    public static final double TILE_PAD_X_PX = 5;
    /** Free space above and below the count inside a port's tile. */
    public static final double TILE_PAD_Y_PX = 3;
    /** Width of the anchor icon in a port's tile. */
    public static final double TILE_ICON_PX = BADGE_PX;
    /** Gap between the anchor icon and the count. */
    public static final double TILE_ICON_GAP_PX = 3;

    private MapSizes() {
    }

    /**
     * The size of a port's count tile "anchor N": the padding, the icon, the gap, the count and the padding wide,
     * and the count's height with the padding above and below. It depends only on the text, so a one-digit count
     * gets a compact tile and a two-digit count one digit wider, at every zoom.
     *
     * @param textWidth the width of the count in pixels
     * @param textHeight the height of the count's font (ascent plus descent) in pixels
     * @return the width and the height
     */
    public static double[] tileSize(double textWidth, double textHeight) {
        double width = TILE_PAD_X_PX + TILE_ICON_PX + TILE_ICON_GAP_PX + textWidth + TILE_PAD_X_PX;
        double height = Math.max(textHeight, TILE_ICON_PX) + 2 * TILE_PAD_Y_PX;
        return new double[] {width, height};
    }

    /**
     * Works out where the icon of a count tile is centred.
     *
     * @param tileX the left edge of a tile
     * @return the x of the middle of its anchor icon
     */
    public static double tileIconCentreX(double tileX) {
        return tileX + TILE_PAD_X_PX + TILE_ICON_PX / 2;
    }

    /**
     * Works out where the count of a count tile starts.
     *
     * @param tileX the left edge of a tile
     * @return the x where its count starts
     */
    public static double tileTextX(double tileX) {
        return tileX + TILE_PAD_X_PX + TILE_ICON_PX + TILE_ICON_GAP_PX;
    }
}
