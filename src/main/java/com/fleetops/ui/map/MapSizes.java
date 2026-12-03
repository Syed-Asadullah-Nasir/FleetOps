package com.fleetops.ui.map;

/** Fixed pixel sizes of the things drawn on the live map. */
public final class MapSizes {

    public static final double PORT_SQUARE_PX = 8;
    public static final double MARKER_LENGTH_PX = 17;
    public static final double MARKER_WIDTH_PX = 13;
    public static final double BADGE_PX = 9;
    public static final double SELECTION_RADIUS_PX = 13;
    public static final double TILE_PAD_X_PX = 5;
    public static final double TILE_PAD_Y_PX = 3;
    public static final double TILE_ICON_PX = BADGE_PX;
    public static final double TILE_ICON_GAP_PX = 3;

    private MapSizes() {
    }

    /** Returns the size of a port's count tile. */
    public static double[] tileSize(double textWidth, double textHeight) {
        double width = TILE_PAD_X_PX + TILE_ICON_PX + TILE_ICON_GAP_PX + textWidth + TILE_PAD_X_PX;
        double height = Math.max(textHeight, TILE_ICON_PX) + 2 * TILE_PAD_Y_PX;
        return new double[] {width, height};
    }

    /** Works out where the icon of a count tile is centred. */
    public static double tileIconCentreX(double tileX) {
        return tileX + TILE_PAD_X_PX + TILE_ICON_PX / 2;
    }

    /** Works out where the count of a count tile starts. */
    public static double tileTextX(double tileX) {
        return tileX + TILE_PAD_X_PX + TILE_ICON_PX + TILE_ICON_GAP_PX;
    }
}
