package com.fleetops.ui.admin;

import com.fleetops.ui.map.LiveMapPanel;
import com.fleetops.ui.map.MapListener;
import com.fleetops.ui.map.MapMode;
import java.awt.BorderLayout;
import java.util.Objects;
import javax.swing.JPanel;

/**
 * Shares one {@link LiveMapPanel} between the Administrator tabs that need a map (Fleet, Ports and
 * Restricted Areas). Only the selected tab shows it, so only one map listens to events and reloads.
 * Moving the panel to another tab takes it off screen and puts it back, which makes it unsubscribe and
 * subscribe again and reload its snapshot (NFR-02).
 *
 * <p>Each tab gets the map's clicks through its own {@link MapListener}; the listener of the tab that was
 * shown before is removed, so a click never reaches a hidden tab.
 */
final class MapHost {

    private final LiveMapPanel map;
    private MapListener listener;

    /**
     * Creates the host.
     *
     * @param map the one map of the Administrator screen
     */
    MapHost(LiveMapPanel map) {
        this.map = Objects.requireNonNull(map, "map");
    }

    /** @return the shared map */
    LiveMapPanel map() {
        return map;
    }

    /** @return the listener of the tab that shows the map now, or {@code null} */
    MapListener listener() {
        return listener;
    }

    /**
     * Puts the map into a tab's slot, in view mode, and gives its clicks to that tab.
     *
     * @param slot the panel of the tab that holds the map (with a border layout)
     * @param tabListener what the tab does with clicks on the map
     */
    void showIn(JPanel slot, MapListener tabListener) {
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(tabListener, "tabListener");
        if (listener != null) {
            map.removeMapListener(listener);
        }
        map.setMode(MapMode.VIEW);
        listener = tabListener;
        map.addMapListener(listener);
        if (map.getParent() != slot) {
            if (map.getParent() != null) {
                java.awt.Container old = map.getParent();
                old.remove(map);
                old.revalidate();
                old.repaint();
            }
            slot.add(map, BorderLayout.CENTER);
            slot.revalidate();
            slot.repaint();
        }
    }
}
