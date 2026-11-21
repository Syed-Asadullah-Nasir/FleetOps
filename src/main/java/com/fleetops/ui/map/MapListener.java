package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.List;

/**
 * Receives what the user does on a {@link LiveMapPanel}. The screens that embed the map (the
 * Administrator, Dispatcher and Vessel Operator screens) implement only the methods they need and
 * pass the values on to their services. All methods are called on the Swing thread.
 */
public interface MapListener {

    /**
     * A vessel was selected, or the selection was cleared (FR-55).
     *
     * @param vessel the selected vessel, or {@code null} when nothing is selected
     */
    default void vesselSelected(VesselMark vessel) {
        // optional
    }

    /**
     * A position was picked in {@link MapMode#PICK_POINT} (FR-23). The map does not check it; the
     * service that receives it does (for example that it lies in the navigable water).
     *
     * @param point the position
     */
    default void pointPicked(GeoPoint point) {
        // optional
    }

    /**
     * The polygon being drawn in {@link MapMode#DRAW_POLYGON} changed: a corner was added or removed,
     * or the drawing was cleared.
     *
     * @param corners the corners so far, possibly empty
     */
    default void polygonChanged(List<GeoPoint> corners) {
        // optional
    }

    /**
     * The polygon being drawn was closed with a double click (FR-17). The map only requires three
     * corners; the service checks the rest (FR-72).
     *
     * @param corners the corners, at least three
     */
    default void polygonClosed(List<GeoPoint> corners) {
        // optional
    }

    /**
     * The map loaded and shows a new snapshot, for example after a clock step or a new alert (NFR-02). A
     * screen that lists the same data, such as the Dispatcher's fleet status table (FR-56), uses it so the
     * data is not loaded twice.
     *
     * @param snapshot the snapshot now shown
     */
    default void snapshotLoaded(MapSnapshot snapshot) {
        // optional
    }

    /**
     * A port was clicked on the map while clicks on places are enabled
     * ({@link LiveMapPanel#setPlaceSelectionEnabled}); the map highlights it but does not move.
     *
     * @param port the port
     */
    default void portSelected(PortMark port) {
        // optional
    }

    /**
     * A restricted area was clicked on the map while clicks on places are enabled
     * ({@link LiveMapPanel#setPlaceSelectionEnabled}); the map highlights it but does not move.
     *
     * @param zone the area, active or inactive
     */
    default void zoneSelected(ZoneShape zone) {
        // optional
    }
}
