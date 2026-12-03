package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.List;

/** Receives what the user does on a LiveMapPanel. */
public interface MapListener {

    /** A vessel was selected, or the selection was cleared (FR-55). */
    default void vesselSelected(VesselMark vessel) {}

    /** A position was picked in MapMode.PICK_POINT (FR-23). */
    default void pointPicked(GeoPoint point) {}

    /** The polygon being drawn changed. */
    default void polygonChanged(List<GeoPoint> corners) {}

    /** The polygon being drawn was closed with a double click (FR-17). */
    default void polygonClosed(List<GeoPoint> corners) {}

    /** The map loaded and shows a new snapshot, for example after a clock step or a new alert (NFR-02). */
    default void snapshotLoaded(MapSnapshot snapshot) {}

    /** A port was clicked on the map. */
    default void portSelected(PortMark port) {}

    /** A restricted area was clicked on the map. */
    default void zoneSelected(ZoneShape zone) {}
}
