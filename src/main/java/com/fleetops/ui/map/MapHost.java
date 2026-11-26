package com.fleetops.ui.map;

import java.awt.BorderLayout;
import java.util.Objects;
import javax.swing.JPanel;

/**
 * Shares one {@link LiveMapPanel} between the tabs of a role screen that need a map (the Administrator's
 * Fleet, Ports and Restricted Areas tabs, the Dispatcher's Dashboard and Voyages tabs). Only the selected
 * tab shows it, so only one map listens to events and reloads. Moving the panel to another tab takes it
 * off screen and puts it back, which makes it unsubscribe and subscribe again and reload its snapshot
 * (NFR-02).
 *
 * <p>Each tab gets the map's clicks through its own {@link MapListener}; the listener of the tab that was
 * shown before is removed, so a click never reaches a hidden tab.
 */
public final class MapHost {

    private final LiveMapPanel map;
    private MapListener listener;

    /**
     * Creates the host.
     *
     * @param map the one map of the role screen
     */
    public MapHost(LiveMapPanel map) {
        this.map = Objects.requireNonNull(map, "map");
    }

    /**
     * Returns the shared map.
     *
     * @return the shared map
     */
    public LiveMapPanel map() {
        return map;
    }

    /**
     * Returns the listener of the tab that shows the map now, or {@code null}.
     *
     * @return the listener of the tab that shows the map now, or {@code null}
     */
    public MapListener listener() {
        return listener;
    }

    /**
     * Puts the map into a tab's slot, in view mode, and gives its clicks to that tab.
     *
     * @param slot the panel of the tab that holds the map (with a border layout)
     * @param tabListener what the tab does with clicks on the map
     */
    public void showIn(JPanel slot, MapListener tabListener) {
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(tabListener, "tabListener");
        if (listener != null) {
            map.removeMapListener(listener);
        }
        map.setMode(MapMode.VIEW);
        if (listener != tabListener) {
            // A highlighted port or area belongs to the tab that asked for it.
            map.clearPlaceSelection();
        }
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
