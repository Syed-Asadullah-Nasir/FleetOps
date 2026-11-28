package com.fleetops.ui.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.RiskLevel;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What the map repaints after a refresh (NFR-02). */
@Tag("unit")
class MapSnapshotDiffTest {

    private static final List<GeoPoint> WATER = List.of(new GeoPoint(24, 51), new GeoPoint(24, 57),
            new GeoPoint(27, 57));

    static VesselMark vessel(int id, double lat, double lng, VesselState state) {
        return new VesselMark(id, "MV-" + id, "Vessel " + id, new GeoPoint(lat, lng), 12, 90, 500,
                VesselStatus.ON_VOYAGE, state, null, null, null, List.of());
    }

    private static MapSnapshot snapshot(List<ZoneShape> zones, VesselMark... vessels) {
        return new MapSnapshot(WATER, List.of(), List.of(vessels), List.of(), zones);
    }

    @Test
    void sameSnapshotChangesNothing() {
        MapSnapshot a = snapshot(List.of(), vessel(1, 25, 52, VesselState.NORMAL));
        MapSnapshotDiff diff = MapSnapshotDiff.between(a, a);
        assertTrue(diff.isEmpty());
    }

    @Test
    void movedVesselIsTheOnlyChange() {
        MapSnapshot before = snapshot(List.of(), vessel(1, 25, 52, VesselState.NORMAL), vessel(2, 25, 53, VesselState.NORMAL));
        MapSnapshot after = snapshot(List.of(), vessel(1, 25.01, 52.02, VesselState.NORMAL), vessel(2, 25, 53, VesselState.NORMAL));

        MapSnapshotDiff diff = MapSnapshotDiff.between(before, after);

        assertFalse(diff.backgroundChanged());
        assertEquals(Set.of(1), diff.changedVessels());
    }

    @Test
    void colourChangeAddedAndRemovedVesselsAreChanges() {
        MapSnapshot before = snapshot(List.of(), vessel(1, 25, 52, VesselState.NORMAL), vessel(2, 25, 53, VesselState.NORMAL));
        MapSnapshot after = snapshot(List.of(), vessel(1, 25, 52, VesselState.LOW_FUEL), vessel(3, 25, 54, VesselState.NORMAL));

        assertEquals(Set.of(1, 2, 3), MapSnapshotDiff.between(before, after).changedVessels());
    }

    @Test
    void newZoneChangesTheBackground() {
        ZoneShape zone = new ZoneShape(1, "Red Zone", null, RiskLevel.HIGH, WATER);
        MapSnapshotDiff diff = MapSnapshotDiff.between(MapSnapshot.empty(), snapshot(List.of(zone)));
        assertTrue(diff.backgroundChanged());
        assertTrue(diff.changedVessels().isEmpty());
    }

    @Test
    void aChangedInactiveAreaChangesTheBackground() {
        ZoneShape zone = new ZoneShape(2, "Patrol", null, RiskLevel.LOW, WATER);
        MapSnapshot after = new MapSnapshot(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(zone));

        assertTrue(MapSnapshotDiff.between(MapSnapshot.empty(), after).backgroundChanged());
    }
}
