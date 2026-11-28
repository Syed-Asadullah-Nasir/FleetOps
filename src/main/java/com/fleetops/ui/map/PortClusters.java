package com.fleetops.ui.map;

import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.PortClusterLayout.Cluster;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Groups the vessels of a snapshot by the port they are at and works out where each is drawn on the screen
 * (approved extension "Port cluster display", UI only). No Swing; the panel passes the projection in.
 */
public final class PortClusters {

    /** Newest arrival first: the latest position change, vessels without one last, then by vessel id. */
    public static final Comparator<VesselMark> NEWEST_FIRST = Comparator
            .comparing(VesselMark::positionUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparingInt(VesselMark::vesselId);

    private PortClusters() {
    }

    /**
     * The vessels at one port and where they are drawn.
     *
     * @param port the port
     * @param x the screen x of the port
     * @param y the screen y of the port
     * @param vessels the vessels at the port, newest arrival first (all of them, drawn or not)
     * @param layout the layout of the ring or the collapsed chip
     */
    public record PortCluster(PortMark port, double x, double y, List<VesselMark> vessels, Cluster layout) {
    }

    /**
     * Where everything is drawn.
     *
     * @param clusters one entry per port that has vessels at it
     * @param positions the screen position of each vessel that is drawn (the middle of its marker); a vessel
     *        that is not in this map is not drawn on the map but is in its port's list
     */
    public record Placement(List<PortCluster> clusters, Map<Integer, double[]> positions) {
        /**
         * Finds the cluster of a port.
         *
         * @param portId a port id
         * @return the cluster of that port, or {@code null}
         */
        public PortCluster cluster(int portId) {
            return clusters.stream().filter(c -> c.port().portId() == portId).findFirst().orElse(null);
        }
    }

    /**
     * Groups the vessels at ports and lays each group out. Vessels at sea are drawn where they are; a vessel at
     * a port is drawn on its port's ring in ring mode and not at all in tile mode or when the port is off the
     * screen (its port's list still shows it).
     *
     * @param snapshot what the map shows
     * @param viewport the projection
     * @param selectedId the selected vessel, or {@code null}
     * @param screen the drawing area
     * @param obstacles overlays the rings should not cover
     * @param ringMode {@code true} to stand the vessels on rings, {@code false} for one tile per port
     * @param overflowSize the size of the "+N" chip
     * @param portChipSize the size of every tile
     * @return the placement
     */
    public static Placement place(MapSnapshot snapshot, MapViewport viewport, Integer selectedId, Box screen,
            List<Box> obstacles, boolean ringMode, double[] overflowSize, double[] portChipSize) {
        return place(snapshot, viewport, selectedId, screen, obstacles, ringMode, overflowSize, count -> portChipSize);
    }

    /**
     * Groups the vessels at ports and lays each group out, as {@link #place(MapSnapshot, MapViewport, Integer, Box,
     * List, boolean, double[], double[])}, with each tile as wide as its count needs. In tile mode, tiles that would
     * cover another tile or another port's square are moved apart with {@link ChipLayout} (the nearest free spot,
     * stacked above or below or beside); a moved tile keeps its count and is joined to its port by a thin line.
     *
     * @param snapshot what the map shows
     * @param viewport the projection
     * @param selectedId the selected vessel, or {@code null}
     * @param screen the drawing area
     * @param obstacles overlays the rings and tiles should not cover
     * @param ringMode {@code true} to stand the vessels on rings, {@code false} for one tile per port
     * @param overflowSize the size of the "+N" chip
     * @param tileSize the size of a tile for a number of vessels
     * @return the placement
     */
    public static Placement place(MapSnapshot snapshot, MapViewport viewport, Integer selectedId, Box screen,
            List<Box> obstacles, boolean ringMode, double[] overflowSize, IntFunction<double[]> tileSize) {
        Map<Integer, List<VesselMark>> byPort = new HashMap<>();
        for (VesselMark vessel : snapshot.vessels()) {
            if (vessel.atPort() != null) {
                byPort.computeIfAbsent(vessel.atPort().portId(), id -> new ArrayList<>()).add(vessel);
            }
        }
        Map<Integer, double[]> positions = new HashMap<>();
        for (VesselMark vessel : snapshot.vessels()) {
            positions.put(vessel.vesselId(), new double[] {viewport.screenX(vessel.position().lng()),
                    viewport.screenY(vessel.position().lat())});
        }
        List<PortCluster> clusters = new ArrayList<>();
        for (PortMark port : snapshot.ports()) {
            List<VesselMark> here = byPort.get(port.portId());
            if (here == null || here.isEmpty()) {
                continue;
            }
            here.sort(NEWEST_FIRST);
            double x = viewport.screenX(port.location().lng());
            double y = viewport.screenY(port.location().lat());
            Cluster layout = PortClusterLayout.layout(x, y, here.stream().map(VesselMark::vesselId).toList(), selectedId,
                    screen, obstacles, ringMode, overflowSize, tileSize.apply(here.size()));
            clusters.add(new PortCluster(port, x, y, List.copyOf(here), layout));
            for (VesselMark vessel : here) {
                positions.remove(vessel.vesselId());
            }
            for (PortClusterLayout.Slot slot : layout.slots()) {
                positions.put(slot.vesselId(), new double[] {slot.x(), slot.y()});
            }
        }
        return new Placement(spreadTiles(clusters, snapshot, viewport, screen, obstacles), positions);
    }

    /**
     * Moves tiles that would cover another tile or another port's square to the nearest free spot, in the order of
     * the ports; a tile that is free stays beside its port.
     */
    static List<PortCluster> spreadTiles(List<PortCluster> clusters, MapSnapshot snapshot, MapViewport viewport,
            Box screen, List<Box> obstacles) {
        List<Integer> withTile = new ArrayList<>();
        List<Box> desired = new ArrayList<>();
        for (int i = 0; i < clusters.size(); i++) {
            Box tile = clusters.get(i).layout().portChip();
            if (tile != null) {
                withTile.add(i);
                desired.add(tile);
            }
        }
        if (desired.size() < 2 && desired.stream().noneMatch(t -> coversASquare(t, snapshot, viewport))) {
            return List.copyOf(clusters);
        }
        List<Box> fixed = new ArrayList<>(obstacles);
        double side = MapSizes.PORT_SQUARE_PX + 2;
        for (PortMark port : snapshot.ports()) {
            fixed.add(Box.centred(viewport.screenX(port.location().lng()), viewport.screenY(port.location().lat()), side,
                    side));
        }
        List<Box> placed = ChipLayout.place(desired, fixed, screen);
        List<PortCluster> spread = new ArrayList<>(clusters);
        for (int k = 0; k < withTile.size(); k++) {
            PortCluster c = clusters.get(withTile.get(k));
            Cluster l = c.layout();
            spread.set(withTile.get(k), new PortCluster(c.port(), c.x(), c.y(), c.vessels(),
                    new Cluster(l.slots(), l.overflowChip(), l.hidden(), l.collapsed(), placed.get(k), l.ring(), l.visible())));
        }
        return List.copyOf(spread);
    }

    private static boolean coversASquare(Box tile, MapSnapshot snapshot, MapViewport viewport) {
        double side = MapSizes.PORT_SQUARE_PX + 2;
        for (PortMark port : snapshot.ports()) {
            if (tile.intersects(Box.centred(viewport.screenX(port.location().lng()),
                    viewport.screenY(port.location().lat()), side, side))) {
                return true;
            }
        }
        return false;
    }
}
