package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.Objects;

/**
 * A place name drawn on the map, for example a country or a sea, read from the bundled label file.
 *
 * @param text the text to draw
 * @param kind what the label names; decides its style and from which zoom it is shown
 * @param position where the middle of the text goes, as [latitude, longitude]
 */
public record MapLabel(String text, Kind kind, GeoPoint position) {

    /** What a label names. The label file uses the first three; ports and vessels come from the data. */
    public enum Kind {
        /** A country, drawn in muted spaced capitals. */
        COUNTRY,
        /** A sea or gulf, drawn in blue italics. */
        SEA,
        /** A strait, drawn like a sea but smaller, and only when zoomed in. */
        STRAIT,
        /** A port name. */
        PORT,
        /** A vessel name. */
        VESSEL
    }

    /**
     * Checks the text and the position of the label.
     *
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the text is blank
     */
    public MapLabel {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(position, "position");
        if (text.isBlank()) {
            throw new IllegalArgumentException("A label needs a text");
        }
    }
}
