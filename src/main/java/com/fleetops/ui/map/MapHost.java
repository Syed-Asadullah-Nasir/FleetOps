package com.fleetops.ui.map;

import java.awt.BorderLayout;
import java.util.Objects;
import javax.swing.JPanel;

/** Shares one live map between the tabs of a role screen. */
public final class MapHost {

    private final LiveMapPanel map;
    private MapListener listener;

    /** Creates the host. */
    public MapHost(LiveMapPanel map) {
        this.map = Objects.requireNonNull(map, "map");
    }

    /** Returns the shared map. */
    public LiveMapPanel map() {
        return map;
    }

    /** Returns the listener of the tab that shows the map now, or null. */
    public MapListener listener() {
        return listener;
    }

    /** Puts the map into a tab's slot, in view mode, and gives its clicks to that tab. */
    public void showIn(JPanel slot, MapListener tabListener) {
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(tabListener, "tabListener");
        if (listener != null) {
            map.removeMapListener(listener);
        }
        map.setMode(MapMode.VIEW);
        if (listener != tabListener) {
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
