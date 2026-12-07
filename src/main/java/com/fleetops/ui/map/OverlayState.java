package com.fleetops.ui.map;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Which overlays of the live map are open, collapsed to a small chip, or all hidden. */
public final class OverlayState {

    /** The overlays that can be collapsed. */
    public enum Overlay {
        TITLE("Map"),
        ZONE_LABELS("Zones"),
        LEGEND("Legend"),
        VESSEL_CARD("Vessel"),
        READOUT("Position"),
        MEASURE("Measure");

        private final String label;

        Overlay(String label) {
            this.label = label;
        }

        /** Returns the short name shown on the chip of a collapsed overlay, for example "Legend". */
        public String label() {
            return label;
        }
    }

    private final Set<Overlay> collapsed = EnumSet.of(Overlay.LEGEND);
    private boolean hidden;

    /** Creates the default state: the legend collapsed, every other overlay open, nothing hidden. */
    public OverlayState() {}

    /** Tells whether an overlay is shown in full. */
    public boolean isOpen(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        return !hidden && !collapsed.contains(overlay);
    }

    /** Tells whether an overlay is collapsed to its chip. */
    public boolean isCollapsed(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        return !hidden && collapsed.contains(overlay);
    }

    /** Returns whether all overlays are hidden. */
    public boolean isHidden() {
        return hidden;
    }

    /** Opens a collapsed overlay or collapses an open one. */
    public void toggle(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        hidden = false;
        if (!collapsed.remove(overlay)) {
            collapsed.add(overlay);
        }
    }

    /** Opens or collapses one overlay. */
    public void setOpen(Overlay overlay, boolean open) {
        Objects.requireNonNull(overlay, "overlay");
        hidden = false;
        if (open) {
            collapsed.remove(overlay);
        } else {
            collapsed.add(overlay);
        }
    }

    /** Hides every overlay, chips included. */
    public void hideAll() {
        hidden = true;
    }

    /** Shows every overlay again, all open. */
    public void showAll() {
        hidden = false;
        collapsed.clear();
    }
}
