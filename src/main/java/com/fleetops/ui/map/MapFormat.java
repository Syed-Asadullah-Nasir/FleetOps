package com.fleetops.ui.map;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.service.fleet.MapSnapshot.VesselMark;
import com.fleetops.service.fleet.MapSnapshot.ZoneShape;
import java.util.Locale;

/** Turns map values into the short texts shown on the map: positions, distances, headings and status names. */
public final class MapFormat {

    private MapFormat() {
    }

    /** Formats a position as in the mockups, for example 26.55°N, 56.20°E (NFR-25). */
    public static String position(GeoPoint point) {
        return latitude(point.lat()) + ", " + longitude(point.lng());
    }

    /** Writes a latitude for display. */
    public static String latitude(double lat) {
        return String.format(Locale.ROOT, "%.2f°%s", Math.abs(lat), lat < 0 ? "S" : "N");
    }

    /** Writes a longitude for display. */
    public static String longitude(double lng) {
        return String.format(Locale.ROOT, "%.2f°%s", Math.abs(lng), lng < 0 ? "W" : "E");
    }

    /** Formats a grid line label: whole degrees without decimals, otherwise as few decimals as needed. */
    public static String gridLabel(double degrees, boolean latitude) {
        double abs = Math.abs(degrees);
        String number = Math.abs(abs - Math.rint(abs)) < 1e-9
                ? String.valueOf((long) Math.rint(abs))
                : String.format(Locale.ROOT, "%.2f", abs).replaceAll("0+$", "");
        String hemisphere = latitude ? (degrees < 0 ? "S" : "N") : (degrees < 0 ? "W" : "E");
        return number + "°" + hemisphere;
    }

    /** Writes a distance for display. */
    public static String distance(double nm) {
        return nm >= 10 || nm == Math.rint(nm)
                ? String.format(Locale.ROOT, "%d NM", Math.round(nm))
                : String.format(Locale.ROOT, "%.1f NM", nm);
    }

    /** Writes a heading for display. */
    public static String heading(double heading) {
        return String.format(Locale.ROOT, "%d°", Math.round(((heading % 360) + 360) % 360));
    }

    /** Writes a speed for display. */
    public static String speed(double knots) {
        return knots == Math.rint(knots)
                ? String.format(Locale.ROOT, "%d kn", Math.round(knots))
                : String.format(Locale.ROOT, "%.1f kn", knots);
    }

    /** Writes an amount of fuel for display. */
    public static String fuel(double tons) {
        return String.format(Locale.ROOT, "%,d t", Math.round(tons));
    }

    /** Says where a vessel is (FR-55). */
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

    /** Says why a vessel is docked. */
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

    /** Tells whether the location is shown as a warning. */
    public static boolean locationWarns(VesselMark vessel) {
        return vessel != null && vessel.atPort() != null && vessel.atPortZone() != null;
    }

    /** Turns an enum constant into words, for example IN_TRANSIT into "In transit". */
    public static String words(Enum<?> value) {
        if (value == null) {
            return "-";
        }
        String text = value.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** Spreads capitals apart as the country names in the mockups, for example I R A N. */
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

    /** Builds the tooltip of a restricted area (FR-22). */
    public static String zoneTooltip(ZoneShape zone, boolean active) {
        String title = zone.name() + " · " + (active ? words(zone.riskLevel()) + " risk" : "inactive");
        String description = zone.description() == null || zone.description().isBlank() ? null : zone.description();
        String second = active ? description
                : words(zone.riskLevel()) + " risk" + (description == null ? "" : " · " + description);
        String open = second != null && second.length() > WRAP_AT ? "<html><div style='width:240px'>" : "<html><div>";
        return open + "<b>" + escape(title) + "</b>" + (second == null ? "" : "<br>" + escape(second)) + "</div></html>";
    }

    private static final int WRAP_AT = 60;

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
