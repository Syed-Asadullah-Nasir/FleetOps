package com.fleetops.ui.map;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Stroke;
import java.util.List;

/**
 * Colours, strokes and legend of the live map. The SRS asks for distinct colours for active restricted
 * areas (FR-22), for the four vessel states with a legend (FR-54) and for exit legs (FR-68), but names
 * no colours. The vessel colours follow the mockups (green, red, amber, blue).
 */
public final class MapStyle {

    /** Land and everything outside the navigable water. */
    public static final Color LAND = new Color(0xE8, 0xE1, 0xD3);
    /** Degree grid lines. */
    public static final Color GRID = new Color(0xD5, 0xCC, 0xBA);
    /** Degree grid labels. */
    public static final Color GRID_TEXT = new Color(0x8A, 0x81, 0x70);
    /** The navigable water. */
    public static final Color WATER = new Color(0xBF, 0xD9, 0xF0);
    /** The edge of the navigable water. */
    public static final Color WATER_EDGE = new Color(0x6E, 0x9C, 0xC8);
    /** The fill of an active restricted area (see-through). */
    public static final Color ZONE_FILL = new Color(0xD3, 0x2F, 0x2F, 60);
    /** The hatching of an active restricted area. */
    public static final Color ZONE_HATCH = new Color(0xC6, 0x28, 0x28, 130);
    /** The edge and label text of an active restricted area. */
    public static final Color ZONE_EDGE = new Color(0xB7, 0x1C, 0x1C);
    /** Outline and label of an inactive restricted area, shown to the Administrator only. */
    public static final Color INACTIVE_ZONE = new Color(0x75, 0x75, 0x75);
    /** A planned route. */
    public static final Color ROUTE = new Color(0x1F, 0x3A, 0x93);
    /** The exit leg out of a restricted area (FR-68). */
    public static final Color EXIT_LEG = new Color(0xD8, 0x1B, 0x60);
    /** Ports. */
    public static final Color PORT = new Color(0x22, 0x22, 0x22);
    /** The ring around the destination port of the selected vessel. */
    public static final Color DESTINATION = new Color(0x1F, 0x5F, 0xA8);
    /** Country names: muted, as in the mockups. */
    public static final Color COUNTRY_TEXT = new Color(0x9C, 0x92, 0x80);
    /** Sea and strait names: blue, as in the mockups. */
    public static final Color SEA_TEXT = new Color(0x4A, 0x7F, 0xB5);
    /** Port and vessel names. */
    public static final Color NAME_TEXT = new Color(0x22, 0x26, 0x2E);
    /** The polygon being drawn. */
    public static final Color DRAFT = new Color(0x7B, 0x1F, 0xA2);
    /** The picked point. */
    public static final Color PICKED = new Color(0x0D, 0x47, 0xA1);
    /** The thin lines from a port to the vessels on its ring. */
    public static final Color CLUSTER_LINE = new Color(0x55, 0x55, 0x55, 170);
    /** Background of the legend, the details card and other boxes. */
    public static final Color PANEL = new Color(255, 255, 255, 255);
    /** Border of those boxes. */
    public static final Color PANEL_BORDER = new Color(0xC8, 0xD0, 0xDC);

    /** A vessel with no problem. */
    public static final Color VESSEL_NORMAL = new Color(0x2E, 0x7D, 0x32);
    /** A vessel whose route is blocked or that is inside a restricted area (FR-67). */
    public static final Color VESSEL_BLOCKED = new Color(0xD3, 0x2F, 0x2F);
    /** A vessel low on fuel. */
    public static final Color VESSEL_LOW_FUEL = new Color(0xF5, 0x9E, 0x0B);
    /** A vessel waiting at a port outside every active area for a route to its destination. */
    public static final Color VESSEL_SHELTERING = new Color(0x7B, 0x4B, 0xB7);
    /** The anchor badge of a vessel at a port. */
    public static final Color ANCHOR_BADGE = new Color(0x1E, 0x2A, 0x44);
    /** Text that warns, for example a port inside a restricted area. */
    public static final Color WARNING_TEXT = new Color(0xB2, 0x5E, 0x09);
    /** A vessel that asked for help. */
    public static final Color VESSEL_HELP = new Color(0x1E, 0x88, 0xE5);

    /** Stroke of a route. */
    public static final Stroke ROUTE_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    /** Stroke of the selected vessel's route. */
    public static final Stroke SELECTED_ROUTE_STROKE = new BasicStroke(4f, BasicStroke.CAP_ROUND,
            BasicStroke.JOIN_ROUND);
    /** Stroke of an exit leg: dashed, so it differs in more than colour. */
    public static final Stroke EXIT_STROKE = new BasicStroke(3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND,
            10f, new float[] {8f, 5f}, 0f);
    /** Stroke of the polygon being drawn. */
    public static final Stroke DRAFT_STROKE = new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND,
            10f, new float[] {6f, 4f}, 0f);

    /** Dashed outline of an inactive restricted area. */
    public static final Stroke INACTIVE_ZONE_STROKE = new BasicStroke(1.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND,
            10f, new float[] {7f, 5f}, 0f);

    /** How a legend swatch is drawn. */
    public enum Swatch {
        /** A vessel triangle. */
        VESSEL,
        /** A solid line. */
        LINE,
        /** A dashed line. */
        DASHED_LINE,
        /** A port square. */
        PORT,
        /** A hatched area. */
        ZONE,
        /** A dashed grey outline. */
        INACTIVE_ZONE,
        /** An alert badge. */
        BADGE,
        /** The anchor badge: the vessel is at a port. */
        ANCHOR,
        /** The droplet badge: the vessel is low on fuel. */
        DROPLET
    }

    /**
     * One row of the legend.
     *
     * @param text the explanation
     * @param swatch how the sample is drawn
     * @param color the colour of the sample
     */
    public record LegendItem(String text, Swatch swatch, Color color) {
    }

    /** The legend (FR-54): vessel states, routes, exit legs, ports, active areas and the alert badge. */
    public static final List<LegendItem> LEGEND = List.of(
            new LegendItem("Vessel - normal", Swatch.VESSEL, VESSEL_NORMAL),
            new LegendItem("Vessel - route blocked", Swatch.VESSEL, VESSEL_BLOCKED),
            new LegendItem("Vessel - low fuel", Swatch.VESSEL, VESSEL_LOW_FUEL),
            new LegendItem("Vessel - help requested", Swatch.VESSEL, VESSEL_HELP),
            new LegendItem("Vessel - at port, waiting for a route", Swatch.VESSEL, VESSEL_SHELTERING),
            new LegendItem("Vessel at port (anchor badge)", Swatch.ANCHOR, ANCHOR_BADGE),
            new LegendItem("Low fuel (droplet badge)", Swatch.DROPLET, VESSEL_LOW_FUEL),
            new LegendItem("Planned route", Swatch.LINE, ROUTE),
            new LegendItem("Exit leg out of an area", Swatch.DASHED_LINE, EXIT_LEG),
            new LegendItem("Port", Swatch.PORT, PORT),
            new LegendItem("Active restricted area", Swatch.ZONE, ZONE_EDGE),
            new LegendItem("Active alert", Swatch.BADGE, severity(AlertSeverity.CRITICAL)));

    /** The extra legend row when the map shows inactive areas (Administrator only). */
    public static final LegendItem INACTIVE_LEGEND_ITEM =
            new LegendItem("Inactive area (Administrator)", Swatch.INACTIVE_ZONE, INACTIVE_ZONE);

    private MapStyle() {
    }

    /**
     * Lists the rows of the map legend.
     *
     * @param withInactiveAreas whether the map shows inactive areas
     * @return the legend rows for the map
     */
    public static List<LegendItem> legend(boolean withInactiveAreas) {
        if (!withInactiveAreas) {
            return LEGEND;
        }
        List<LegendItem> items = new java.util.ArrayList<>(LEGEND);
        items.add(items.size() - 1, INACTIVE_LEGEND_ITEM);
        return List.copyOf(items);
    }

    /**
     * Gives the colour of a vessel marker.
     *
     * @param state a vessel colour state (FR-54)
     * @return its colour
     */
    public static Color vessel(VesselState state) {
        return switch (state) {
            case NORMAL -> VESSEL_NORMAL;
            case ROUTE_BLOCKED -> VESSEL_BLOCKED;
            case LOW_FUEL -> VESSEL_LOW_FUEL;
            case HELP_REQUESTED -> VESSEL_HELP;
            case SHELTERING -> VESSEL_SHELTERING;
        };
    }

    /**
     * Gives the colour of the mark in the alert badge.
     *
     * @param severity an alert severity
     * @return the colour of the "!" in the alert badge
     */
    public static Color severity(AlertSeverity severity) {
        return switch (severity) {
            case CRITICAL -> new Color(0xB7, 0x1C, 0x1C);
            case WARNING -> new Color(0xE6, 0x51, 0x00);
            case INFORMATION -> new Color(0x15, 0x65, 0xC0);
        };
    }
}
