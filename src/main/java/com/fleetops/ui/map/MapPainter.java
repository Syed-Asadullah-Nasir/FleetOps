package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot.AlertMark;
import com.fleetops.service.fleet.MapSnapshot.PortMark;
import com.fleetops.service.fleet.MapSnapshot.RouteLine;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.map.LabelLayout.Box;
import com.fleetops.ui.map.LabelLayout.Candidate;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws the layers of the live map with Java2D from the snapshot and the viewport only (NFR-26): no
 * tiles, no images, no network. It holds no state; {@link LiveMapPanel} decides what to draw and when.
 */
final class MapPainter {

    /** Half the size of the box that is repainted when a vessel changes (marker, ring and badge). */
    static final double VESSEL_REPAINT_HALF = 16;
    /** Half the size of a vessel marker as an obstacle for names. */
    static final double VESSEL_OBSTACLE_HALF = 8;
    /** Gap between a vessel or port and its name. */
    static final double NAME_GAP = 13;
    /** Radius of the ring drawn around a vessel at a port. */
    static final double PORT_RING_RADIUS = 12;
    /** Margin between the edge of the map and the boxes drawn on it. */
    static final int MARGIN = 12;
    /** Width of the vessel details card. */
    static final int CARD_WIDTH = 270;
    /** Latitude labels of the grid are not drawn above this y, where the header is. */
    static final int GRID_LABEL_TOP = 56;
    /** Height of the cursor position box. */
    static final int READOUT_HEIGHT = 22;

    static final Font COUNTRY_FONT = Theme.font(Font.BOLD, 12);
    static final Font SEA_FONT = Theme.font(Font.ITALIC, 14);
    static final Font STRAIT_FONT = Theme.font(Font.ITALIC, 11);
    static final Font PORT_FONT = Theme.font(Font.BOLD, 11);
    static final Font VESSEL_FONT = Theme.font(Font.PLAIN, 10);
    static final Font SMALL_FONT = Theme.font(Font.PLAIN, 10);
    static final Font BOX_FONT = Theme.font(Font.PLAIN, 11);
    static final Font BOX_BOLD_FONT = Theme.font(Font.BOLD, 11);
    static final Font CARD_TITLE_FONT = Theme.font(Font.BOLD, 13);

    private static final String[] CARD_LABELS = {"Position", "Location", "Speed", "Heading", "Fuel", "Destination",
        "Voyage status"};
    private static final int CARD_ROW = 17;
    private static final int CARD_MAX_ALERTS = 3;
    private static final int LEGEND_ROW = 18;
    private static final int LEGEND_SWATCH = 26;

    private MapPainter() {
    }

    /**
     * Turns on anti-aliasing for shapes and text.
     *
     * @param g the graphics
     */
    static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    // --- background layers (cached) -------------------------------------------------------------------

    static void paintLand(Graphics2D g, int width, int height) {
        g.setColor(MapStyle.LAND);
        g.fillRect(0, 0, width, height);
    }

    /** Degree grid with labels along the bottom (longitude) and the left edge (latitude). */
    static void paintGrid(Graphics2D g, MapViewport vp) {
        double step = vp.gridStepDegrees(90);
        MapViewport.Bounds visible = vp.visibleBounds();
        g.setStroke(new BasicStroke(1f));
        g.setFont(SMALL_FONT);
        FontMetrics fm = g.getFontMetrics();
        for (double lng = Math.ceil(visible.minLng() / step) * step; lng <= visible.maxLng(); lng += step) {
            double x = vp.screenX(lng);
            g.setColor(MapStyle.GRID);
            g.draw(new Line2D.Double(x, 0, x, vp.getHeight()));
            String text = MapFormat.gridLabel(round(lng), false);
            g.setColor(MapStyle.GRID_TEXT);
            g.drawString(text, (float) (x - fm.stringWidth(text) / 2.0), vp.getHeight() - 4f);
        }
        for (double lat = Math.ceil(visible.minLat() / step) * step; lat <= visible.maxLat(); lat += step) {
            double y = vp.screenY(lat);
            g.setColor(MapStyle.GRID);
            g.draw(new Line2D.Double(0, y, vp.getWidth(), y));
            if (y > GRID_LABEL_TOP && y < vp.getHeight() - 20) {
                g.setColor(MapStyle.GRID_TEXT);
                g.drawString(MapFormat.gridLabel(round(lat), true), 4f, (float) (y - 3));
            }
        }
    }

    static void paintWater(Graphics2D g, MapViewport vp, List<GeoPoint> water) {
        if (water.size() < 3) {
            return;
        }
        Path2D shape = polygon(vp, water);
        g.setColor(MapStyle.WATER);
        g.fill(shape);
        g.setColor(MapStyle.WATER_EDGE);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }

    /**
     * Draws the active restricted areas, hatched (FR-22). Their names are written inside them by
     * {@link #paintZoneName}; the full "name · risk" text is the tooltip.
     */
    static void paintZones(Graphics2D g, MapViewport vp, List<ZoneShape> zones) {
        for (ZoneShape zone : zones) {
            if (zone.corners().size() < 3) {
                continue;
            }
            Path2D shape = polygon(vp, zone.corners());
            g.setColor(MapStyle.ZONE_FILL);
            g.fill(shape);
            Shape oldClip = g.getClip();
            g.clip(shape);
            Rectangle2D r = shape.getBounds2D();
            g.setColor(MapStyle.ZONE_HATCH);
            g.setStroke(new BasicStroke(1.2f));
            for (double d = -r.getHeight(); d < r.getWidth(); d += 8) {
                g.draw(new Line2D.Double(r.getX() + d, r.getMaxY(), r.getX() + d + r.getHeight(), r.getY()));
            }
            g.setClip(oldClip);
            g.setColor(MapStyle.ZONE_EDGE);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }
    }

    /**
     * Draws the inactive restricted areas the Administrator gets (never another role): a dashed grey
     * outline without fill; the name is written inside in grey. They do not block routes.
     */
    static void paintInactiveZones(Graphics2D g, MapViewport vp, List<ZoneShape> zones) {
        for (ZoneShape zone : zones) {
            if (zone.corners().size() < 3) {
                continue;
            }
            Path2D shape = polygon(vp, zone.corners());
            g.setColor(MapStyle.INACTIVE_ZONE);
            g.setStroke(MapStyle.INACTIVE_ZONE_STROKE);
            g.draw(shape);
        }
    }

    /**
     * Draws the outline of the selected restricted area thicker, over the cached background (Administrator's
     * Restricted Areas tab).
     *
     * @param g the graphics
     * @param vp the projection
     * @param zone the area
     * @param active whether it is active (red) or inactive (grey)
     */
    static void paintZoneHighlight(Graphics2D g, MapViewport vp, ZoneShape zone, boolean active) {
        if (zone.corners().size() < 3) {
            return;
        }
        Path2D shape = polygon(vp, zone.corners());
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(ZONE_HIGHLIGHT_WIDTH + 3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.setColor(active ? MapStyle.ZONE_EDGE : MapStyle.INACTIVE_ZONE);
        g.setStroke(new BasicStroke(ZONE_HIGHLIGHT_WIDTH, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }

    /** Width of the selected restricted area's outline, in pixels (the normal outline is 2 px). */
    static final float ZONE_HIGHLIGHT_WIDTH = 4.5f;
    /** Radius of the ring around a selected port, in pixels, the same at every zoom. */
    static final double PORT_HIGHLIGHT_RADIUS = 10;

    /**
     * Draws the ring around the selected port's square (Administrator's Ports tab).
     *
     * @param g the graphics
     * @param x the port's x on the screen
     * @param y the port's y on the screen
     */
    static void paintPortHighlight(Graphics2D g, double x, double y) {
        double r = PORT_HIGHLIGHT_RADIUS;
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(4.5f));
        g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
        g.setColor(MapStyle.DESTINATION);
        g.setStroke(new BasicStroke(2.5f));
        g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
    }

    /**
     * @param size the font size in points
     * @return the font of the restricted-area names written inside the areas: italic, like the sea names
     */
    static Font zoneFont(float size) {
        return SEA_FONT.deriveFont(Font.ITALIC, size);
    }

    /**
     * Writes a restricted area's name inside the area, where {@link ZoneLabelLayout} placed it, with a thin white
     * halo so it can be read over the hatching and, for a name centred on an area too small for it, over the water
     * and land around it. No chip, no frame.
     *
     * @param g the graphics
     * @param label where and how large the name is written
     * @param text the area's name
     * @param color the colour: the zone edge colour, or grey for an inactive area
     */
    static void paintZoneName(Graphics2D g, ZoneLabelLayout.Label label, String text, Color color) {
        g.setFont(zoneFont(label.fontSize()));
        FontMetrics fm = g.getFontMetrics();
        float x = (float) (label.x() - fm.stringWidth(text) / 2.0);
        float y = (float) (label.y() - (fm.getAscent() + fm.getDescent()) / 2.0 + fm.getAscent());
        g.setColor(ZONE_NAME_HALO);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    g.drawString(text, x + dx, y + dy);
                }
            }
        }
        g.setColor(color);
        g.drawString(text, x, y);
    }

    /** The halo behind the zone names. */
    private static final Color ZONE_NAME_HALO = new Color(255, 255, 255, 190);

    /** Room on the right of a header for its arrow. */
    static final int ARROW_SPACE = 16;
    /** Height of a collapsed overlay chip. */
    static final int CHIP_HEIGHT = 24;

    /**
     * Draws the small arrow of a collapsible overlay: pointing down when it is open, right when collapsed.
     * Drawn with Java2D, so it does not depend on the font having an arrow character.
     *
     * @param g the graphics
     * @param cx the centre x
     * @param cy the centre y
     * @param open whether the overlay is open
     * @param color the colour
     */
    static void paintArrow(Graphics2D g, double cx, double cy, boolean open, Color color) {
        Path2D p = new Path2D.Double();
        if (open) {
            p.moveTo(cx - 4, cy - 2);
            p.lineTo(cx + 4, cy - 2);
            p.lineTo(cx, cy + 3);
        } else {
            p.moveTo(cx - 2, cy - 4);
            p.lineTo(cx + 3, cy);
            p.lineTo(cx - 2, cy + 4);
        }
        p.closePath();
        g.setColor(color);
        g.fill(p);
    }

    /** Colour of the measure line and its labels. */
    static final Color MEASURE_COLOR = new Color(0x6A, 0x1B, 0x9A);
    /** Size of the measure overlay. */
    static final int MEASURE_WIDTH = 300;
    static final int MEASURE_HEIGHT = 74;

    /**
     * Draws the measure line through the clicked points with a small "12.3 NM" label on each leg.
     *
     * @param g the graphics
     * @param vp the projection
     * @param model the points and distances
     */
    static void paintMeasureLine(Graphics2D g, MapViewport vp, MeasureModel model) {
        List<GeoPoint> points = model.points();
        List<Double> legs = model.legsNm();
        g.setColor(MEASURE_COLOR);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, new float[] {6f, 4f}, 0f));
        for (int i = 1; i < points.size(); i++) {
            g.draw(segment(vp, points.get(i - 1), points.get(i)));
        }
        for (GeoPoint p : points) {
            double x = vp.screenX(p.lng());
            double y = vp.screenY(p.lat());
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(x - 4, y - 4, 8, 8));
            g.setColor(MEASURE_COLOR);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(x - 4, y - 4, 8, 8));
        }
        for (int i = 1; i < points.size(); i++) {
            double x = (vp.screenX(points.get(i - 1).lng()) + vp.screenX(points.get(i).lng())) / 2;
            double y = (vp.screenY(points.get(i - 1).lat()) + vp.screenY(points.get(i).lat())) / 2;
            paintTextBox(g, MeasureModel.format(legs.get(i - 1)), x, y - 12, MEASURE_COLOR, true);
        }
    }

    /**
     * Draws the measure overlay: its header with the arrow, the total, the note that it is not a route, and
     * a "Clear" link.
     *
     * @param g the graphics
     * @param box where it goes
     * @param model the points and distances
     * @return where the "Clear" link is, for clicks
     */
    static Rectangle2D paintMeasurePanel(Graphics2D g, Rectangle2D box, MeasureModel model) {
        panel(g, box);
        double x = box.getX() + 10;
        double y = box.getY() + 17;
        g.setFont(BOX_BOLD_FONT);
        g.setColor(MEASURE_COLOR);
        g.drawString("Measure", (float) x, (float) y);
        paintArrow(g, box.getMaxX() - ARROW_SPACE / 2.0 - 4, y - 4, true, Theme.TEXT_MUTED);
        int legs = model.legsNm().size();
        y += 19;
        g.setColor(Theme.TEXT);
        g.drawString("Total " + MeasureModel.format(model.totalNm()) + (legs == 1 ? " (1 leg)" : " (" + legs + " legs)"),
                (float) x, (float) y);
        g.setFont(BOX_FONT);
        FontMetrics fm = g.getFontMetrics();
        String clear = "Clear";
        double clearX = box.getMaxX() - 10 - fm.stringWidth(clear);
        g.setColor(Theme.PRIMARY);
        g.drawString(clear, (float) clearX, (float) y);
        Rectangle2D clearBox = new Rectangle2D.Double(clearX - 4, y - fm.getAscent() - 2, fm.stringWidth(clear) + 8,
                fm.getHeight() + 4);
        y += 18;
        g.setColor(Theme.TEXT_MUTED);
        g.drawString(fit(fm, MeasureModel.NOTE, box.getWidth() - 20), (float) x, (float) y);
        return clearBox;
    }

    /**
     * Returns the size of the chip a collapsed overlay leaves.
     *
     * @param fm the metrics of {@link #BOX_BOLD_FONT}
     * @param name the overlay's name, for example "Legend"
     * @return the chip box at (0, 0)
     */
    static Rectangle2D chipSize(FontMetrics fm, String name) {
        return new Rectangle2D.Double(0, 0, fm.stringWidth(name) + 20 + ARROW_SPACE, CHIP_HEIGHT);
    }

    /**
     * Draws the chip of a collapsed overlay: its name and an arrow pointing right.
     *
     * @param g the graphics
     * @param box where the chip goes
     * @param name the overlay's name
     */
    static void paintChip(Graphics2D g, Rectangle2D box, String name) {
        panel(g, box);
        g.setFont(BOX_BOLD_FONT);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        g.drawString(name, (float) (box.getX() + 10), (float) (box.getCenterY() + fm.getAscent() / 2.0 - 2));
        paintArrow(g, box.getMaxX() - ARROW_SPACE / 2.0 - 4, box.getCenterY(), false, Theme.TEXT_MUTED);
    }

    /** Routes of the active voyages; exit legs dashed in their own colour (FR-53, FR-68). */
    static void paintRoutes(Graphics2D g, MapViewport vp, List<RouteLine> routes) {
        for (RouteLine route : routes) {
            paintRoute(g, vp, route, MapStyle.ROUTE_STROKE);
        }
    }

    private static void paintRoute(Graphics2D g, MapViewport vp, RouteLine route, java.awt.Stroke normal) {
        List<GeoPoint> points = route.points();
        for (int i = 0; i + 1 < points.size(); i++) {
            boolean exit = i + 1 < route.exitLegPoints();
            g.setColor(exit ? MapStyle.EXIT_LEG : MapStyle.ROUTE);
            g.setStroke(exit ? MapStyle.EXIT_STROKE : normal);
            g.draw(segment(vp, points.get(i), points.get(i + 1)));
        }
    }

    /** Side of the black port square, in pixels ({@link MapSizes#PORT_SQUARE_PX}). */
    static final double PORT_SQUARE = MapSizes.PORT_SQUARE_PX;

    /**
     * Draws every port as a black square of the same size at every zoom, also with vessels at it and inside a
     * restricted area. Tiles and rings are drawn beside it and never change it.
     *
     * @param g the graphics
     * @param vp the projection
     * @param ports the ports
     */
    static void paintPorts(Graphics2D g, MapViewport vp, List<PortMark> ports) {
        for (PortMark port : ports) {
            double x = vp.screenX(port.location().lng());
            double y = vp.screenY(port.location().lat());
            double side = PORT_SQUARE;
            Rectangle2D square = new Rectangle2D.Double(x - side / 2, y - side / 2, side, side);
            g.setColor(MapStyle.PORT);
            g.fill(square);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(1f));
            g.draw(square);
        }
    }

    /**
     * Returns the places a port name may be drawn at, most wanted first: to the right of the port, or to
     * the left when a vessel is at it (the vessel's own name stays on the right), then above, below and
     * the corners, then the same one step further out.
     */
    static List<Box> portNameOptions(FontMetrics fm, String text, double x, double y, boolean withVessel, double ringRadius) {
        double w = fm.stringWidth(text);
        double h = fm.getAscent() + fm.getDescent();
        double near = withVessel ? PORT_RING_RADIUS + 4 : NAME_GAP;
        double beyond = ringRadius + PortClusterLayout.FOOTPRINT_PX / 2 + 4;
        double[] distances = ringRadius > 0 ? new double[] {near, near + h + 4, beyond, beyond + h + 4}
                : new double[] {near, near + h + 4};
        List<Box> options = new java.util.ArrayList<>();
        for (double d : distances) {
            Box right = new Box(x + d, y - h / 2, w, h);
            Box left = new Box(x - d - w, y - h / 2, w, h);
            options.add(withVessel ? left : right);
            options.add(withVessel ? right : left);
            options.add(new Box(x - w / 2, y - d - h, w, h));
            options.add(new Box(x - w / 2, y + d, w, h));
            options.add(new Box(x + d, y - d - h, w, h));
            options.add(new Box(x - d - w, y - d - h, w, h));
            options.add(new Box(x + d, y + d, w, h));
            options.add(new Box(x - d - w, y + d, w, h));
        }
        return options;
    }

    /**
     * Returns where a name would be drawn: centred on a place name's position, or to the right of a port
     * or vessel.
     */
    static Box nameBox(FontMetrics fm, MapLabel.Kind kind, String text, double x, double y) {
        double w = fm.stringWidth(text);
        double h = fm.getAscent() + fm.getDescent();
        return switch (kind) {
            case PORT, VESSEL -> new Box(x + NAME_GAP, y - h / 2, w, h);
            default -> Box.centred(x, y, w, h);
        };
    }

    /** @return the font a kind of name is drawn with */
    static Font fontFor(MapLabel.Kind kind) {
        return switch (kind) {
            case COUNTRY -> COUNTRY_FONT;
            case SEA -> SEA_FONT;
            case STRAIT -> STRAIT_FONT;
            case PORT -> PORT_FONT;
            case VESSEL -> VESSEL_FONT;
        };
    }

    /** @return the text drawn for a name: country names are spaced capitals */
    static String textFor(MapLabel.Kind kind, String text) {
        return kind == MapLabel.Kind.COUNTRY ? MapFormat.spaced(text) : text;
    }

    /** Draws chosen names; the key of each candidate is the text to draw. */
    static void paintNames(Graphics2D g, List<? extends Candidate<String>> names) {
        for (Candidate<String> name : names) {
            g.setFont(fontFor(name.kind()));
            g.setColor(switch (name.kind()) {
                case COUNTRY -> MapStyle.COUNTRY_TEXT;
                case SEA, STRAIT -> MapStyle.SEA_TEXT;
                default -> MapStyle.NAME_TEXT;
            });
            FontMetrics fm = g.getFontMetrics();
            g.drawString(name.key(), (float) name.box().x(), (float) (name.box().y() + fm.getAscent()));
        }
    }

    // --- overlay layers (painted every time) ----------------------------------------------------------

    /** The selected vessel's route, thicker, with its length, and a ring on its destination port. */
    static void paintSelectedRoute(Graphics2D g, MapViewport vp, RouteLine route, PortMark destination) {
        if (route != null) {
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i + 1 < route.points().size(); i++) {
                g.draw(segment(vp, route.points().get(i), route.points().get(i + 1)));
            }
            paintRoute(g, vp, route, MapStyle.SELECTED_ROUTE_STROKE);
            paintDistanceLabel(g, vp, route);
        }
        if (destination != null) {
            double x = vp.screenX(destination.location().lng());
            double y = vp.screenY(destination.location().lat());
            g.setColor(MapStyle.DESTINATION);
            g.setStroke(new BasicStroke(2.5f));
            g.draw(new Ellipse2D.Double(x - 10, y - 10, 20, 20));
        }
    }

    private static void paintDistanceLabel(Graphics2D g, MapViewport vp, RouteLine route) {
        List<GeoPoint> points = route.points();
        double total = 0;
        for (int i = 0; i + 1 < points.size(); i++) {
            total += screenLength(vp, points.get(i), points.get(i + 1));
        }
        double half = total / 2;
        double x = vp.screenX(points.get(0).lng());
        double y = vp.screenY(points.get(0).lat());
        for (int i = 0; i + 1 < points.size(); i++) {
            double len = screenLength(vp, points.get(i), points.get(i + 1));
            if (len > 0 && half <= len) {
                double t = half / len;
                x = vp.screenX(points.get(i).lng()) + t * (vp.screenX(points.get(i + 1).lng()) - vp.screenX(points.get(i).lng()));
                y = vp.screenY(points.get(i).lat()) + t * (vp.screenY(points.get(i + 1).lat()) - vp.screenY(points.get(i).lat()));
                break;
            }
            half -= len;
        }
        paintTextBox(g, MapFormat.distance(route.distanceNm()), x, y - 16, MapStyle.ROUTE, true);
    }

    /** A vessel triangle turned to its heading (FR-53), coloured by state (FR-54), with alert badge. */
    static void paintVessel(Graphics2D g, MapViewport vp, VesselMark vessel, boolean selected) {
        paintVesselAt(g, vp.screenX(vessel.position().lng()), vp.screenY(vessel.position().lat()), vessel, selected);
    }

    /** Draws a vessel marker with its badges at a screen position (a ring place at a port, or its own position). */
    static void paintVesselAt(Graphics2D g, double x, double y, VesselMark vessel, boolean selected) {
        if (selected) {
            // Tight: the marker's size (10 px from its centre) plus 3 px, a thin line, the same at every zoom.
            g.setColor(MapStyle.DESTINATION);
            g.setStroke(new BasicStroke(1.4f));
            g.draw(new Ellipse2D.Double(x - SELECTION_RADIUS, y - SELECTION_RADIUS, 2 * SELECTION_RADIUS, 2 * SELECTION_RADIUS));
        }
        Shape triangle = triangle(x, y, vessel.heading(), 1.0);
        g.setColor(MapStyle.vessel(vessel.state()));
        g.fill(triangle);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(triangle);
        // Badges at fixed pixel offsets: alert top-left, low fuel top-right, at port bottom-right.
        AlertMark worst = vessel.worstAlert();
        if (worst != null) {
            paintBadge(g, x - 9, y - 9, MapStyle.severity(worst.severity()));
        }
        if (vessel.lowFuel()) {
            paintDroplet(g, x + 9, y - 9);
        }
        if (vessel.atPort() != null) {
            paintAnchor(g, x + 9, y + 8);
        }
    }

    // --- port clusters (approved extension "Port cluster display") -------------------------------------

    /** Height of the "+N" and port chips on the map. */
    static final double CLUSTER_CHIP_HEIGHT = 20;

    /** @return the size of the "+N" chip */
    static double[] overflowChipSize(FontMetrics fm, int hidden) {
        return new double[] {fm.stringWidth("+" + hidden) + 24, CLUSTER_CHIP_HEIGHT};
    }

    /**
     * @param fm the metrics of {@link #BOX_BOLD_FONT}
     * @param count the number of vessels at the port
     * @return the size of the port's tile: icon, count and a small padding ({@link MapSizes#tileSize})
     */
    static double[] portChipSize(FontMetrics fm, int count) {
        return MapSizes.tileSize(fm.stringWidth(String.valueOf(count)), fm.getAscent() + fm.getDescent());
    }

    /** Thin lines from the port to the markers on its ring (and to the "+N" chip), drawn under the markers. */
    static void paintClusterLines(Graphics2D g, PortClusters.PortCluster cluster) {
        g.setColor(MapStyle.CLUSTER_LINE);
        g.setStroke(new BasicStroke(1f));
        for (PortClusterLayout.Slot slot : cluster.layout().slots()) {
            g.draw(new Line2D.Double(cluster.x(), cluster.y(), slot.x(), slot.y()));
        }
        Box chip = cluster.layout().overflowChip();
        if (chip != null) {
            g.draw(new Line2D.Double(cluster.x(), cluster.y(), chip.x() + chip.width() / 2, chip.y() + chip.height() / 2));
        }
        Box tile = cluster.layout().portChip();
        if (tile != null && tileIsAway(cluster.x(), cluster.y(), tile)) {
            double[] near = nearestPoint(tile, cluster.x(), cluster.y());
            g.draw(new Line2D.Double(cluster.x(), cluster.y(), near[0], near[1]));
        }
    }

    /**
     * Whether a tile was moved away from its port (to keep it off another tile), so a thin line joins them.
     *
     * @param px the port's x
     * @param py the port's y
     * @param tile the tile
     * @return {@code true} when the tile is farther from the port than its normal place beside the square
     */
    static boolean tileIsAway(double px, double py, Box tile) {
        double[] near = nearestPoint(tile, px, py);
        return Math.hypot(near[0] - px, near[1] - py) > PortClusterLayout.TILE_GAP_PX + 2;
    }

    private static double[] nearestPoint(Box box, double x, double y) {
        return new double[] {Math.max(box.x(), Math.min(x, box.x() + box.width())),
            Math.max(box.y(), Math.min(y, box.y() + box.height()))};
    }

    /** The "+N" chip of a port with more vessels than the ring shows; its arrow points down, up when the list is open. */
    static void paintOverflowChip(Graphics2D g, Box box, int hidden, boolean open) {
        RoundRectangle2D shape = new RoundRectangle2D.Double(box.x(), box.y(), box.width(), box.height(), 10, 10);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.setColor(Theme.TEXT);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(shape);
        g.setFont(BOX_BOLD_FONT);
        FontMetrics fm = g.getFontMetrics();
        g.drawString("+" + hidden, (float) (box.x() + 7), (float) (box.y() + (box.height() + fm.getAscent() - fm.getDescent()) / 2));
        double ax = box.x() + box.width() - 9;
        double ay = box.y() + box.height() / 2;
        Path2D arrow = new Path2D.Double();
        double d = open ? -1 : 1;
        arrow.moveTo(ax - 3.5, ay - 1.5 * d);
        arrow.lineTo(ax + 3.5, ay - 1.5 * d);
        arrow.lineTo(ax, ay + 2.5 * d);
        arrow.closePath();
        g.fill(arrow);
    }

    /**
     * The tile of a port with vessels at it when zoomed out: an anchor, the count and a border in the most urgent
     * colour; with the selection outline when the selected vessel is at that port.
     */
    static void paintPortChip(Graphics2D g, Box box, int count, Color border, boolean selected) {
        if (selected) {
            g.setColor(MapStyle.DESTINATION);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new RoundRectangle2D.Double(box.x() - 4, box.y() - 4, box.width() + 8, box.height() + 8, 14, 14));
        }
        RoundRectangle2D shape = new RoundRectangle2D.Double(box.x(), box.y(), box.width(), box.height(), 10, 10);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.setColor(border);
        g.setStroke(new BasicStroke(2.4f));
        g.draw(shape);
        paintAnchor(g, MapSizes.tileIconCentreX(box.x()), box.y() + box.height() / 2);
        g.setColor(Theme.TEXT);
        g.setFont(BOX_BOLD_FONT);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(String.valueOf(count), (float) MapSizes.tileTextX(box.x()),
                (float) (box.y() + (box.height() + fm.getAscent() - fm.getDescent()) / 2));
    }

    /** Radius of the selection ring around a vessel marker ({@link MapSizes#SELECTION_RADIUS_PX}). */
    static final double SELECTION_RADIUS = MapSizes.SELECTION_RADIUS_PX;

    /** The low-fuel droplet badge: a small orange drop with a white edge, centred at (cx, cy). */
    static void paintDroplet(Graphics2D g, double cx, double cy) {
        Path2D drop = new Path2D.Double();
        drop.moveTo(cx, cy - 5);
        drop.curveTo(cx + 1.5, cy - 2.5, cx + 4, cy - 0.5, cx + 4, cy + 1.5);
        drop.curveTo(cx + 4, cy + 4, cx + 2.2, cy + 5, cx, cy + 5);
        drop.curveTo(cx - 2.2, cy + 5, cx - 4, cy + 4, cx - 4, cy + 1.5);
        drop.curveTo(cx - 4, cy - 0.5, cx - 1.5, cy - 2.5, cx, cy - 5);
        drop.closePath();
        g.setColor(MapStyle.VESSEL_LOW_FUEL);
        g.fill(drop);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.2f));
        g.draw(drop);
    }

    /** The at-port anchor badge: a small dark square with a white anchor, centred at (cx, cy). */
    static void paintAnchor(Graphics2D g, double cx, double cy) {
        Rectangle2D square = new Rectangle2D.Double(cx - 4.5, cy - 4.5, 9, 9);
        g.setColor(MapStyle.ANCHOR_BADGE);
        g.fill(square);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1f));
        g.draw(square);
        g.setStroke(new BasicStroke(0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Double(cx - 1, cy - 3.4, 2, 2));
        g.draw(new Line2D.Double(cx, cy - 1.4, cx, cy + 3));
        g.draw(new Line2D.Double(cx - 1.8, cy - 0.6, cx + 1.8, cy - 0.6));
        g.draw(new java.awt.geom.Arc2D.Double(cx - 2.8, cy - 0.2, 5.6, 4, 180, 180, java.awt.geom.Arc2D.OPEN));
    }

    private static void paintBadge(Graphics2D g, double cx, double cy, Color color) {
        Ellipse2D circle = new Ellipse2D.Double(cx - 4.5, cy - 4.5, 9, 9);
        g.setColor(Color.WHITE);
        g.fill(circle);
        g.setColor(color);
        g.setStroke(new BasicStroke(1.3f));
        g.draw(circle);
        g.setFont(Theme.font(Font.BOLD, 8));
        FontMetrics fm = g.getFontMetrics();
        g.drawString("!", (float) (cx - fm.stringWidth("!") / 2.0), (float) (cy + fm.getAscent() / 2.0 - 1));
    }

    private static Shape triangle(double x, double y, double heading, double size) {
        Path2D p = new Path2D.Double();
        p.moveTo(0, -10 * size);
        p.lineTo(6.5 * size, 7 * size);
        p.lineTo(0, 4 * size);
        p.lineTo(-6.5 * size, 7 * size);
        p.closePath();
        AffineTransform t = AffineTransform.getTranslateInstance(x, y);
        t.rotate(Math.toRadians(heading));
        return t.createTransformedShape(p);
    }

    /** Colour of a polygon being drawn that cannot be saved (crossing edges). */
    static final Color INVALID_DRAFT = new Color(0xE6, 0x51, 0x00);

    /**
     * The polygon being drawn: dashed edges and hollow corners, closed or not. A closed polygon also gets a small
     * handle on the middle of each edge (drag it to insert a corner). An invalid polygon is drawn in the warning
     * colour.
     */
    static void paintDraft(Graphics2D g, MapViewport vp, List<GeoPoint> corners, boolean closed, boolean valid) {
        Color colour = valid ? MapStyle.DRAFT : INVALID_DRAFT;
        if (corners.isEmpty()) {
            return;
        }
        Path2D path = new Path2D.Double();
        for (int i = 0; i < corners.size(); i++) {
            double x = vp.screenX(corners.get(i).lng());
            double y = vp.screenY(corners.get(i).lat());
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        if (closed) {
            path.closePath();
            g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 50));
            g.fill(path);
        }
        g.setColor(colour);
        g.setStroke(MapStyle.DRAFT_STROKE);
        g.draw(path);
        g.setStroke(new BasicStroke(2f));
        for (GeoPoint corner : corners) {
            Ellipse2D dot = new Ellipse2D.Double(vp.screenX(corner.lng()) - 5, vp.screenY(corner.lat()) - 5, 10, 10);
            g.setColor(Color.WHITE);
            g.fill(dot);
            g.setColor(colour);
            g.draw(dot);
        }
        if (closed && corners.size() >= 3) {
            g.setStroke(new BasicStroke(1.5f));
            for (int i = 0; i < corners.size(); i++) {
                GeoPoint a = corners.get(i);
                GeoPoint b = corners.get((i + 1) % corners.size());
                double x = (vp.screenX(a.lng()) + vp.screenX(b.lng())) / 2;
                double y = (vp.screenY(a.lat()) + vp.screenY(b.lat())) / 2;
                Rectangle2D handle = new Rectangle2D.Double(x - 3.5, y - 3.5, 7, 7);
                g.setColor(Color.WHITE);
                g.fill(handle);
                g.setColor(colour);
                g.draw(handle);
            }
        }
    }

    /** The picked point as a pin with cross hairs. */
    static void paintPicked(Graphics2D g, MapViewport vp, GeoPoint point) {
        double x = vp.screenX(point.lng());
        double y = vp.screenY(point.lat());
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(4f));
        g.draw(new Line2D.Double(x - 11, y, x + 11, y));
        g.draw(new Line2D.Double(x, y - 11, x, y + 11));
        g.setColor(MapStyle.PICKED);
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(x - 11, y, x + 11, y));
        g.draw(new Line2D.Double(x, y - 11, x, y + 11));
        g.draw(new Ellipse2D.Double(x - 6, y - 6, 12, 12));
    }

    /** @return the size of the legend box */
    static Rectangle2D legendSize(FontMetrics fm, List<MapStyle.LegendItem> items) {
        int w = 0;
        for (MapStyle.LegendItem item : items) {
            w = Math.max(w, fm.stringWidth(item.text()));
        }
        return new Rectangle2D.Double(0, 0, w + LEGEND_SWATCH + 26 + ARROW_SPACE, (items.size() + 1) * LEGEND_ROW + 12);
    }

    /** The legend of colours and symbols (FR-54). */
    static void paintLegend(Graphics2D g, Rectangle2D box, List<MapStyle.LegendItem> items) {
        panel(g, box);
        g.setFont(BOX_BOLD_FONT);
        g.setColor(Theme.TEXT);
        double x = box.getX() + 10;
        double y = box.getY() + 6 + LEGEND_ROW - 4;
        g.drawString("Legend", (float) x, (float) y);
        paintArrow(g, box.getMaxX() - ARROW_SPACE / 2.0 - 4, y - 4, true, Theme.TEXT_MUTED);
        g.setFont(BOX_FONT);
        for (MapStyle.LegendItem item : items) {
            y += LEGEND_ROW;
            double cy = y - 4;
            double sx = x + LEGEND_SWATCH / 2.0;
            switch (item.swatch()) {
                case VESSEL -> {
                    g.setColor(item.color());
                    g.fill(triangle(sx, cy, 0, 0.75));
                }
                case LINE -> {
                    g.setColor(item.color());
                    g.setStroke(MapStyle.ROUTE_STROKE);
                    g.draw(new Line2D.Double(x, cy, x + LEGEND_SWATCH - 4, cy));
                }
                case DASHED_LINE -> {
                    g.setColor(item.color());
                    g.setStroke(MapStyle.EXIT_STROKE);
                    g.draw(new Line2D.Double(x, cy, x + LEGEND_SWATCH - 4, cy));
                }
                case PORT -> {
                    g.setColor(item.color());
                    g.fill(new Rectangle2D.Double(sx - 4, cy - 4, 8, 8));
                }
                case ZONE -> {
                    Rectangle2D r = new Rectangle2D.Double(x + 2, cy - 6, LEGEND_SWATCH - 8, 12);
                    g.setColor(MapStyle.ZONE_FILL);
                    g.fill(r);
                    Shape oldClip = g.getClip();
                    g.clip(r);
                    g.setColor(MapStyle.ZONE_HATCH);
                    g.setStroke(new BasicStroke(1f));
                    for (double d = -r.getHeight(); d < r.getWidth(); d += 5) {
                        g.draw(new Line2D.Double(r.getX() + d, r.getMaxY(), r.getX() + d + r.getHeight(), r.getY()));
                    }
                    g.setClip(oldClip);
                    g.setColor(item.color());
                    g.setStroke(new BasicStroke(1.5f));
                    g.draw(r);
                }
                case INACTIVE_ZONE -> {
                    g.setColor(item.color());
                    g.setStroke(MapStyle.INACTIVE_ZONE_STROKE);
                    g.draw(new Rectangle2D.Double(x + 2, cy - 6, LEGEND_SWATCH - 8, 12));
                }
                case BADGE -> paintBadge(g, sx, cy, item.color());
                case ANCHOR -> {
                    g.setColor(MapStyle.VESSEL_NORMAL);
                    g.fill(triangle(sx - 3, cy, 0, 0.6));
                    paintAnchor(g, sx + 4, cy + 3);
                }
                case DROPLET -> paintDroplet(g, sx, cy);
                default -> {
                    // every swatch is handled above
                }
            }
            g.setFont(BOX_FONT);
            g.setColor(Theme.TEXT);
            g.drawString(item.text(), (float) (x + LEGEND_SWATCH + 6), (float) y);
        }
    }

    /** A scale bar in nautical miles, at most {@code maxPx} long, with its right end at {@code right}. */
    static void paintScaleBar(Graphics2D g, MapViewport vp, double right, double baseline, double maxPx) {
        double nm = vp.scaleBarNm(maxPx);
        if (nm <= 0) {
            return;
        }
        double len = nm / vp.nmPerPixel();
        double left = right - len;
        g.setFont(SMALL_FONT);
        FontMetrics fm = g.getFontMetrics();
        panel(g, new Rectangle2D.Double(left - 8, baseline - fm.getHeight() - 10, len + 16, fm.getHeight() + 16));
        g.setColor(Theme.TEXT);
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(left, baseline, right, baseline));
        g.draw(new Line2D.Double(left, baseline - 5, left, baseline + 1));
        g.draw(new Line2D.Double(right, baseline - 5, right, baseline + 1));
        String text = MapFormat.distance(nm);
        g.drawString(text, (float) (left + (len - fm.stringWidth(text)) / 2), (float) (baseline - 6));
    }

    /** A north arrow; the projection always has north up. */
    static void paintCompass(Graphics2D g, double cx, double cy) {
        g.setColor(MapStyle.PANEL);
        Ellipse2D circle = new Ellipse2D.Double(cx - 17, cy - 17, 34, 34);
        g.fill(circle);
        g.setColor(MapStyle.PANEL_BORDER);
        g.setStroke(new BasicStroke(1f));
        g.draw(circle);
        Path2D north = new Path2D.Double();
        north.moveTo(cx, cy - 12);
        north.lineTo(cx + 5, cy);
        north.lineTo(cx - 5, cy);
        north.closePath();
        Path2D south = new Path2D.Double();
        south.moveTo(cx, cy + 12);
        south.lineTo(cx + 5, cy);
        south.lineTo(cx - 5, cy);
        south.closePath();
        g.setColor(MapStyle.VESSEL_BLOCKED);
        g.fill(north);
        g.setColor(Theme.TEXT_MUTED);
        g.fill(south);
        g.setFont(Theme.font(Font.BOLD, 10));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        g.drawString("N", (float) (cx - fm.stringWidth("N") / 2.0), (float) (cy - 19));
    }

    /** A small box with the position under the mouse. */
    static void paintReadout(Graphics2D g, Rectangle2D box, String text) {
        panel(g, box);
        g.setFont(BOX_FONT);
        g.setColor(Theme.TEXT);
        FontMetrics fm = g.getFontMetrics();
        double textArea = box.getWidth() - ARROW_SPACE;
        g.drawString(text, (float) (box.getX() + (textArea - fm.stringWidth(text)) / 2.0),
                (float) (box.getCenterY() + fm.getAscent() / 2.0 - 2));
        paintArrow(g, box.getMaxX() - ARROW_SPACE / 2.0 - 2, box.getCenterY(), true, Theme.TEXT_MUTED);
    }

    /** @return the height of the details card of a vessel */
    static int cardHeight(VesselMark vessel) {
        int alerts = Math.min(vessel.alerts().size(), CARD_MAX_ALERTS) + (vessel.alerts().size() > CARD_MAX_ALERTS ? 1 : 0);
        int docked = MapFormat.docked(vessel) == null ? 0 : 6 + 2 * CARD_ROW;
        return 46 + CARD_LABELS.length * CARD_ROW + docked + (alerts == 0 ? 0 : 10 + (alerts + 1) * CARD_ROW) + 8;
    }

    /** The details of the selected vessel (FR-55). */
    static void paintCard(Graphics2D g, Rectangle2D box, VesselMark vessel) {
        panel(g, box);
        double x = box.getX() + 12;
        double y = box.getY() + 20;
        g.setFont(CARD_TITLE_FONT);
        g.setColor(Theme.TEXT);
        g.drawString(vessel.code() + "  " + vessel.name(), (float) x, (float) y);
        paintArrow(g, box.getMaxX() - ARROW_SPACE / 2.0 - 6, y - 5, true, Theme.TEXT_MUTED);
        y += 18;
        g.setColor(MapStyle.vessel(vessel.state()));
        g.fill(new Ellipse2D.Double(x, y - 8, 8, 8));
        g.setFont(BOX_BOLD_FONT);
        g.drawString(vessel.state().label(), (float) (x + 13), (float) y);
        String[] values = {MapFormat.position(vessel.position()), MapFormat.location(vessel),
            MapFormat.speed(vessel.speedKnots()),
            MapFormat.heading(vessel.heading()), MapFormat.fuel(vessel.fuelT()),
            vessel.destination() == null ? "No active voyage" : vessel.destination(),
            MapFormat.words(vessel.voyageStatus())};
        g.setFont(BOX_FONT);
        for (int i = 0; i < CARD_LABELS.length; i++) {
            y += CARD_ROW;
            g.setColor(Theme.TEXT_MUTED);
            g.drawString(CARD_LABELS[i], (float) x, (float) y);
            g.setColor(i == 1 && MapFormat.locationWarns(vessel) ? MapStyle.WARNING_TEXT : Theme.TEXT);
            g.drawString(fit(g.getFontMetrics(), values[i], box.getMaxX() - x - 96 - 8), (float) (x + 96), (float) y);
        }
        String docked = MapFormat.docked(vessel);
        if (docked != null) {
            y += 6;
            g.setColor(Theme.PRIMARY);
            for (String line : wrap(g.getFontMetrics(), docked, box.getWidth() - 24, 2)) {
                y += CARD_ROW;
                g.drawString(line, (float) x, (float) y);
            }
        }
        if (!vessel.alerts().isEmpty()) {
            y += CARD_ROW + 10;
            g.setFont(BOX_BOLD_FONT);
            g.setColor(Theme.TEXT);
            g.drawString("Active alerts (" + vessel.alerts().size() + ")", (float) x, (float) y);
            g.setFont(BOX_FONT);
            FontMetrics fm = g.getFontMetrics();
            int shown = 0;
            for (AlertMark alert : vessel.alerts()) {
                if (shown == CARD_MAX_ALERTS) {
                    y += CARD_ROW;
                    g.setColor(Theme.TEXT_MUTED);
                    g.drawString("+ " + (vessel.alerts().size() - shown) + " more", (float) (x + 14), (float) y);
                    break;
                }
                y += CARD_ROW;
                paintBadge(g, x + 5, y - 4, MapStyle.severity(alert.severity()));
                g.setColor(Theme.TEXT);
                String text = alert.message() == null || alert.message().isBlank()
                        ? MapFormat.words(alert.type()) : alert.message();
                g.drawString(fit(fm, text, box.getWidth() - 40), (float) (x + 14), (float) y);
                shown++;
            }
        }
    }

    /** A message in the middle of the map, for example when nothing has been imported yet. */
    static void paintMessage(Graphics2D g, int width, int height, String text) {
        g.setFont(Theme.font(Font.PLAIN, 13));
        FontMetrics fm = g.getFontMetrics();
        double w = Math.min(width - 2.0 * MARGIN, fm.stringWidth(text) + 32);
        String shown = fit(fm, text, w - 32);
        Rectangle2D box = new Rectangle2D.Double((width - w) / 2, height / 2.0 - 22, w, 44);
        panel(g, box);
        g.setColor(Theme.TEXT);
        g.drawString(shown, (float) (box.getX() + 16), (float) (box.getCenterY() + fm.getAscent() / 2.0 - 2));
    }

    // --- helpers -------------------------------------------------------------------------------------

    private static void paintTextBox(Graphics2D g, String text, double cx, double cy, Color color, boolean bold) {
        g.setFont(bold ? BOX_BOLD_FONT : BOX_FONT);
        FontMetrics fm = g.getFontMetrics();
        double w = fm.stringWidth(text) + 10;
        double h = fm.getHeight() + 2;
        Rectangle2D box = new Rectangle2D.Double(cx - w / 2, cy - h / 2, w, h);
        g.setColor(Color.WHITE);
        g.fill(box);
        g.setColor(color);
        g.setStroke(new BasicStroke(1f));
        g.draw(box);
        g.drawString(text, (float) (box.getX() + 5), (float) (box.getY() + 1 + fm.getAscent()));
    }

    private static void panel(Graphics2D g, Rectangle2D box) {
        RoundRectangle2D shape = new RoundRectangle2D.Double(box.getX(), box.getY(), box.getWidth(), box.getHeight(), 8, 8);
        g.setColor(MapStyle.PANEL);
        g.fill(shape);
        g.setColor(MapStyle.PANEL_BORDER);
        g.setStroke(new BasicStroke(1f));
        g.draw(shape);
    }

    /** Breaks a text into at most {@code maxLines} lines that fit the width; the last line ends with "..." if cut. */
    static List<String> wrap(FontMetrics fm, String text, double maxWidth, int maxLines) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        String[] words = text.split(" ");
        for (int i = 0; i < words.length; i++) {
            String next = line.length() == 0 ? words[i] : line + " " + words[i];
            if (fm.stringWidth(next) <= maxWidth || line.length() == 0) {
                line = new StringBuilder(next);
                continue;
            }
            if (lines.size() == maxLines - 1) {
                StringBuilder rest = new StringBuilder(line);
                for (int k = i; k < words.length; k++) {
                    rest.append(' ').append(words[k]);
                }
                lines.add(fit(fm, rest.toString(), maxWidth));
                return lines;
            }
            lines.add(line.toString());
            line = new StringBuilder(words[i]);
        }
        lines.add(fit(fm, line.toString(), maxWidth));
        return lines;
    }

    private static String fit(FontMetrics fm, String text, double maxWidth) {
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && fm.stringWidth(cut + "...") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    private static Path2D polygon(MapViewport vp, List<GeoPoint> corners) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < corners.size(); i++) {
            double x = vp.screenX(corners.get(i).lng());
            double y = vp.screenY(corners.get(i).lat());
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.closePath();
        return path;
    }

    private static Line2D segment(MapViewport vp, GeoPoint a, GeoPoint b) {
        return new Line2D.Double(vp.screenX(a.lng()), vp.screenY(a.lat()), vp.screenX(b.lng()), vp.screenY(b.lat()));
    }

    private static double screenLength(MapViewport vp, GeoPoint a, GeoPoint b) {
        return Math.hypot(vp.screenX(b.lng()) - vp.screenX(a.lng()), vp.screenY(b.lat()) - vp.screenY(a.lat()));
    }

    private static double round(double degrees) {
        return Math.rint(degrees * 1000) / 1000;
    }
}
