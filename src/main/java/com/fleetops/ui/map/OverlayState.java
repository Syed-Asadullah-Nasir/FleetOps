package com.fleetops.ui.map;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Which overlays of the live map are open, collapsed to a small chip, or all hidden. Kept in memory for the
 * session of one map; nothing is stored. Pure (no Swing), unit-tested.
 *
 * <p>By default the legend is collapsed and every other overlay is open. "Hide all" hides every overlay,
 * chips included (the scale bar and the north arrow stay); "Show all" shows and opens every overlay again.
 * Opening or collapsing one overlay while all are hidden shows them again first.
 */
public final class OverlayState {

    /** The overlays that can be collapsed. */
    public enum Overlay {
        /** The title chip with the vessel and port counts. */
        TITLE("Map"),
        /**
         * The names written inside the restricted areas. "Collapsed" means switched off in the Layers menu; they
         * leave no chip.
         */
        ZONE_LABELS("Zones"),
        /** The legend of colours and symbols. */
        LEGEND("Legend"),
        /** The info card of the selected vessel, with its alerts. */
        VESSEL_CARD("Vessel"),
        /** The cursor position readout. */
        READOUT("Position"),
        /** The distances of the measure tool. */
        MEASURE("Measure");

        private final String label;

        Overlay(String label) {
            this.label = label;
        }

        /**
         * Returns the short name shown on the chip of a collapsed overlay, for example "Legend".
         *
         * @return the short name shown on the chip of a collapsed overlay, for example "Legend"
         */
        public String label() {
            return label;
        }
    }

    private final Set<Overlay> collapsed = EnumSet.of(Overlay.LEGEND);
    private boolean hidden;

    /** Creates the default state: the legend collapsed, every other overlay open, nothing hidden. */
    public OverlayState() {
        // the field initialisers above are the default state
    }

    /**
     * Tells whether an overlay is shown in full.
     *
     * @param overlay the overlay
     * @return {@code true} if it is open and overlays are not hidden
     */
    public boolean isOpen(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        return !hidden && !collapsed.contains(overlay);
    }

    /**
     * Tells whether an overlay is collapsed to its chip.
     *
     * @param overlay the overlay
     * @return {@code true} if it is collapsed and overlays are not hidden
     */
    public boolean isCollapsed(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        return !hidden && collapsed.contains(overlay);
    }

    /**
     * Returns whether all overlays are hidden.
     *
     * @return whether all overlays are hidden
     */
    public boolean isHidden() {
        return hidden;
    }

    /**
     * Opens a collapsed overlay or collapses an open one. While all overlays are hidden, they are shown again
     * first.
     *
     * @param overlay the overlay
     */
    public void toggle(Overlay overlay) {
        Objects.requireNonNull(overlay, "overlay");
        hidden = false;
        if (!collapsed.remove(overlay)) {
            collapsed.add(overlay);
        }
    }

    /**
     * Opens or collapses one overlay. While all overlays are hidden, they are shown again first, as with
     * {@link #toggle}.
     *
     * @param overlay the overlay
     * @param open {@code true} to open it, {@code false} to collapse it
     */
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
