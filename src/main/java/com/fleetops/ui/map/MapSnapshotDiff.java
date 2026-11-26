package com.fleetops.ui.map;

import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * What changed between two snapshots, so the map repaints only that (NFR-02). The background (water,
 * ports, routes and restricted areas) is drawn once into a cached picture; when only vessels changed,
 * only their old and new places on the screen are repainted. It uses no Swing, so it can be unit-tested.
 *
 * @param backgroundChanged whether the water, ports, routes or restricted areas changed
 * @param changedVessels the ids of vessels that were added, removed or changed in any way
 */
public record MapSnapshotDiff(boolean backgroundChanged, Set<Integer> changedVessels) {

    /** Copies the set, so the result cannot change afterwards. */
    public MapSnapshotDiff {
        changedVessels = Set.copyOf(changedVessels);
    }

    /**
     * Compares two snapshots.
     *
     * @param before the snapshot drawn now
     * @param after the new snapshot
     * @return what changed
     */
    public static MapSnapshotDiff between(MapSnapshot before, MapSnapshot after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        boolean background = !before.water().equals(after.water()) || !before.ports().equals(after.ports())
                || !before.routes().equals(after.routes()) || !before.zones().equals(after.zones())
                || !before.inactiveZones().equals(after.inactiveZones());
        Map<Integer, VesselMark> old = new HashMap<>();
        before.vessels().forEach(v -> old.put(v.vesselId(), v));
        Set<Integer> changed = new TreeSet<>();
        for (VesselMark now : after.vessels()) {
            VesselMark was = old.remove(now.vesselId());
            if (!now.equals(was)) {
                changed.add(now.vesselId());
            }
        }
        changed.addAll(old.keySet());
        return new MapSnapshotDiff(background, changed);
    }

    /**
     * Returns {@code true} if nothing changed.
     *
     * @return {@code true} if nothing changed
     */
    public boolean isEmpty() {
        return !backgroundChanged && changedVessels.isEmpty();
    }
}
