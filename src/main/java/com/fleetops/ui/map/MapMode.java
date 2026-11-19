package com.fleetops.ui.map;

/**
 * What a click on the {@link LiveMapPanel} does. Users never type coordinates; they click the map
 * (FR-17, FR-23). Dragging always pans and the mouse wheel always zooms, whatever the mode (FR-55).
 */
public enum MapMode {
    /** A click selects the vessel under the mouse and shows its details (FR-55). */
    VIEW,
    /** A click picks one position, for example a voyage origin or a vessel position (FR-23). */
    PICK_POINT,
    /**
     * Clicks add the corners of a polygon, for example a restricted area (FR-17). A double click closes
     * it (at least three corners), Backspace removes the last corner and Escape starts again.
     */
    DRAW_POLYGON,
    /**
     * Clicks add points of a straight-line measurement (approved extension, UI only); right-click or
     * Backspace removes the last point and Escape clears them. Vessels are not selected meanwhile.
     */
    MEASURE
}
