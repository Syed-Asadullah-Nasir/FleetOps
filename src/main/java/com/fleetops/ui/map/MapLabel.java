package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import java.util.Objects;

/** A place name drawn on the map, for example a country or a sea, read from the bundled label file. */
public record MapLabel(String text, Kind kind, GeoPoint position) {

    /** What a label names. */
    public enum Kind {
        COUNTRY,
        SEA,
        STRAIT,
        PORT,
        VESSEL
    }

    /** Checks the text and the position of the label. */
    public MapLabel {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(position, "position");
        if (text.isBlank()) {
            throw new IllegalArgumentException("A label needs a text");
        }
    }
}
