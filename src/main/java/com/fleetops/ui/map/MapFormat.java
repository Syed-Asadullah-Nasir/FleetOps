package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.Locale;

/**
 * Turns map values into the short texts shown on the map: positions, distances, headings and status
 * names. It uses no Swing, so it can be unit-tested. Numbers always use a dot, whatever the locale.
 */
public final class MapFormat {

    private MapFormat() {
    }

    /**
     * Formats a position as in the mockups, for example {@code 26.55°N, 56.20°E} (NFR-25).
     *
     * @param point the position
     * @return the text
     */
    public static String position(GeoPoint point) {
        return latitude(point.lat()) + ", " + longitude(point.lng());
    }

    /**
     * Writes a latitude for display.
     *
     * @param lat a latitude in degrees
     * @return the latitude with two decimals and N or S, for example {@code 26.55°N}
     */
    public static String latitude(double lat) {
        return String.format(Locale.ROOT, "%.2f°%s", Math.abs(lat), lat < 0 ? "S" : "N");
    }

    /**
     * Writes a longitude for display.
     *
     * @param lng a longitude in degrees
     * @return the longitude with two decimals and E or W, for example {@code 56.20°E}
     */
    public static String longitude(double lng) {
        return String.format(Locale.ROOT, "%.2f°%s", Math.abs(lng), lng < 0 ? "W" : "E");
    }

    /**
     * Formats a grid line label: whole degrees without decimals, otherwise as few decimals as needed.
     *
     * @param degrees the value
     * @param latitude {@code true} for a latitude (N/S), {@code false} for a longitude (E/W)
     * @return for example {@code 26°N} or {@code 56.5°E}
     */
    public static String gridLabel(double degrees, boolean latitude) {
        double abs = Math.abs(degrees);
        String number = Math.abs(abs - Math.rint(abs)) < 1e-9
                ? String.valueOf((long) Math.rint(abs))
                : String.format(Locale.ROOT, "%.2f", abs).replaceAll("0+$", "");
        String hemisphere = latitude ? (degrees < 0 ? "S" : "N") : (degrees < 0 ? "W" : "E");
        return number + "°" + hemisphere;
    }

    /**
     * Writes a distance for display.
     *
     * @param nm a distance in nautical miles
     * @return whole miles from 10 on, otherwise one decimal; for example {@code 322 NM} or {@code 2.5 NM}
     */
    public static String distance(double nm) {
        return nm >= 10 || nm == Math.rint(nm)
                ? String.format(Locale.ROOT, "%d NM", Math.round(nm))
                : String.format(Locale.ROOT, "%.1f NM", nm);
    }

    /**
     * Writes a heading for display.
     *
     * @param heading degrees clockwise from north
     * @return for example {@code 105°}
     */
    public static String heading(double heading) {
        return String.format(Locale.ROOT, "%d°", Math.round(((heading % 360) + 360) % 360));
    }

    /**
     * Writes a speed for display.
     *
     * @param knots a speed
     * @return for example {@code 14 kn} or {@code 9.5 kn}
     */
    public static String speed(double knots) {
        return knots == Math.rint(knots)
                ? String.format(Locale.ROOT, "%d kn", Math.round(knots))
                : String.format(Locale.ROOT, "%.1f kn", knots);
    }

    /**
     * Writes an amount of fuel for display.
     *
     * @param tons fuel in tons
     * @return whole tons with a thousands separator, for example {@code 6,800 t}
     */
    public static String fuel(double tons) {
        return String.format(Locale.ROOT, "%,d t", Math.round(tons));
    }

    /**
     * Says where a vessel is (FR-55): at sea, at a port (within the position tolerance), at a port inside an
     * active restricted area, or waiting at a port for a route to its destination.
     *
     * @param vessel the vessel, or {@code null}
     * @return for example "At sea", "At port Sohar", "At port Bandar Abbas, inside restricted area Hormuz Red
     *         Zone" or "At port Sohar - waiting for a route to Muscat"; "-" for {@code null}
     */
    public static String location(VesselMark vessel) {
        if (vessel == null) {
            return "-";
        }
        if (vessel.atPort() == null) {
            return "At sea";
        }
        String port = "At port " + vessel.atPort().name();
        if (vessel.atPortZone() != null) {
            return port + ", inside restricted area " + vessel.atPortZone();
        }
        if (vessel.state() == com.fleetops.service.fleet.MapSnapshot.VesselState.SHELTERING) {
            return port + " - waiting for a route" + (vessel.destination() == null ? "" : " to " + vessel.destination());
        }
        return port;
    }

    /**
     * Says why a vessel is docked, for the voyage details and the map's info card (display only; the colour rules
     * of FR-67 are unchanged). The first that applies: the port lies in an active restricted area, the vessel
     * shelters there waiting for a route, it is low on fuel, it has no active voyage; otherwise it is just docked.
     * Nothing is said for a vessel at sea or at its own destination port (that has its own "already at port" box).
     *
     * @param vessel the vessel, or {@code null}
     * @return the sentence, or {@code null} when there is nothing to say
     */
    public static String docked(VesselMark vessel) {
        if (vessel == null || vessel.atPort() == null) {
            return null;
        }
        if (vessel.destinationPortId() != null && vessel.destinationPortId() == vessel.atPort().portId()) {
            return null;
        }
        String at = vessel.name() + " is docked at " + vessel.atPort().name();
        if (vessel.atPortZone() != null) {
            return at + ", which lies inside the restricted area " + vessel.atPortZone() + ".";
        }
        if (vessel.state() == com.fleetops.service.fleet.MapSnapshot.VesselState.SHELTERING) {
            return at + " for shelter, waiting for a route" + (vessel.destination() == null ? "" : " to " + vessel.destination())
                    + ".";
        }
        if (vessel.lowFuel()) {
            return at + " with low fuel.";
        }
        if (vessel.voyageStatus() == null) {
            return at + "; no active voyage.";
        }
        return at + ".";
    }

    /**
     * Tells whether the location is shown as a warning (amber): the vessel is at a port inside an active
     * restricted area.
     *
     * @param vessel the vessel, or {@code null}
     * @return {@code true} if the port lies inside an active area
     */
    public static boolean locationWarns(VesselMark vessel) {
        return vessel != null && vessel.atPort() != null && vessel.atPortZone() != null;
    }

    /**
     * Turns an enum constant into words, for example {@code IN_TRANSIT} into "In transit".
     *
     * @param value the constant, or {@code null}
     * @return the words, or "-" for {@code null}
     */
    public static String words(Enum<?> value) {
        if (value == null) {
            return "-";
        }
        String text = value.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /**
     * Spreads capitals apart as the country names in the mockups, for example {@code I R A N}. Spaces
     * inside the name become three spaces so the words stay apart.
     *
     * @param text the name
     * @return the spaced name
     */
    public static String spaced(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (i > 0) {
                out.append(' ');
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * The tooltip of a restricted area on the map (FR-22): the full "name · risk" line in bold, then the
     * description, wrapped so that it stays readable at every zoom. An inactive area (only the Administrator sees
     * those) says "inactive" and gives its risk level on the second line.
     *
     * @param zone the area
     * @param active whether the area is active
     * @return the tooltip as HTML; the texts are escaped
     */
    public static String zoneTooltip(ZoneShape zone, boolean active) {
        String title = zone.name() + " · " + (active ? words(zone.riskLevel()) + " risk" : "inactive");
        String description = zone.description() == null || zone.description().isBlank() ? null : zone.description();
        String second = active ? description
                : words(zone.riskLevel()) + " risk" + (description == null ? "" : " · " + description);
        // Only a long description gets a width, so a short tooltip stays small.
        String open = second != null && second.length() > WRAP_AT ? "<html><div style='width:240px'>" : "<html><div>";
        return open + "<b>" + escape(title) + "</b>" + (second == null ? "" : "<br>" + escape(second)) + "</div></html>";
    }

    /** Descriptions longer than this are wrapped in the zone tooltip. */
    private static final int WRAP_AT = 60;

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
