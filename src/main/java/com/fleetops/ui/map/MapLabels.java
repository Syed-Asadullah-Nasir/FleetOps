package com.fleetops.ui.map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fleetops.domain.model.GeoPoint;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reads the country, sea and strait names that are shipped with FleetOps in {@value #RESOURCE}. The
 * file is read from the class path, never from the network (NFR-26). Reading takes a moment, so call
 * {@link #bundled()} off the Swing thread the first time.
 */
public final class MapLabels {

    /** The class-path location of the bundled label file. */
    public static final String RESOURCE = "/map/labels.json";

    private static final Logger LOGGER = Logger.getLogger(MapLabels.class.getName());
    private static final Set<MapLabel.Kind> FILE_KINDS = EnumSet.of(MapLabel.Kind.COUNTRY, MapLabel.Kind.SEA,
            MapLabel.Kind.STRAIT);

    private static volatile List<MapLabel> bundled;

    private MapLabels() {
    }

    /**
     * Returns the bundled labels, reading the file on the first call only.
     *
     * @return the labels; empty if the file is missing or unreadable (the problem is logged)
     */
    public static List<MapLabel> bundled() {
        List<MapLabel> labels = bundled;
        if (labels == null) {
            synchronized (MapLabels.class) {
                labels = bundled;
                if (labels == null) {
                    labels = read(MapLabels.class.getResourceAsStream(RESOURCE));
                    bundled = labels;
                }
            }
        }
        return labels;
    }

    /**
     * Reads labels from a JSON stream of the form
     * {@code {"labels": [{"text": "IRAN", "type": "COUNTRY", "position": [28.9, 53.2]}]}}. Entries with
     * a missing text, an unknown type or an invalid position are skipped and logged.
     *
     * @param in the stream, closed afterwards; {@code null} gives an empty list
     * @return the valid labels in file order
     */
    public static List<MapLabel> read(InputStream in) {
        if (in == null) {
            LOGGER.warning("The map label file " + RESOURCE + " is missing; the map is drawn without place names");
            return List.of();
        }
        List<MapLabel> labels = new ArrayList<>();
        try (InputStream stream = in) {
            JsonNode root = new ObjectMapper().readTree(stream);
            JsonNode list = root == null ? null : root.get("labels");
            if (list == null || !list.isArray()) {
                LOGGER.warning("The map label file has no \"labels\" list");
                return List.of();
            }
            int index = 0;
            for (JsonNode node : list) {
                index++;
                MapLabel label = toLabel(node);
                if (label == null) {
                    LOGGER.warning("Map label " + index + " is not valid and was skipped: " + node);
                } else {
                    labels.add(label);
                }
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "The map label file could not be read", e);
            return List.of();
        }
        return List.copyOf(labels);
    }

    private static MapLabel toLabel(JsonNode node) {
        JsonNode text = node.get("text");
        JsonNode type = node.get("type");
        JsonNode position = node.get("position");
        if (text == null || !text.isTextual() || text.asText().isBlank() || type == null || !type.isTextual()
                || position == null || !position.isArray() || position.size() != 2
                || !position.get(0).isNumber() || !position.get(1).isNumber()) {
            return null;
        }
        try {
            MapLabel.Kind kind = MapLabel.Kind.valueOf(type.asText());
            if (!FILE_KINDS.contains(kind)) {
                return null;
            }
            return new MapLabel(text.asText(), kind, new GeoPoint(position.get(0).asDouble(), position.get(1).asDouble()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
