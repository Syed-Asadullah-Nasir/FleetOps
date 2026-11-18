package com.fleetops.ui.admin;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.ReportData;
import com.fleetops.ui.map.MapFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Turns the content of a report into plain text for the Reports tab (FR-61, FR-62): the vessel, route,
 * distance, fuel, alerts and incidents of each voyage. A report for a period without voyages shows the
 * service's "There is no data" message instead (FR-88). Formatting only; no Swing, so it is unit-tested.
 */
final class ReportText {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String NONE = "none";

    private ReportText() {
    }

    /**
     * Formats a report.
     *
     * @param report the report content
     * @return the text to show
     */
    static String format(ReportData report) {
        Objects.requireNonNull(report, "report");
        StringBuilder out = new StringBuilder();
        out.append(report.getTitle()).append('\n');
        out.append("Generated ").append(time(report.getGeneratedAt()));
        if (report.getGeneratedBy() != null) {
            out.append(" by ").append(report.getGeneratedBy());
        }
        out.append('\n');
        if (report.isNoData() || report.getVoyages().isEmpty()) {
            out.append('\n').append(report.getMessage() == null ? "There is no data." : report.getMessage()).append('\n');
            return out.toString();
        }
        if (report.getMessage() != null && !report.getMessage().isBlank()) {
            out.append(report.getMessage()).append('\n');
        }
        out.append(report.getVoyages().size()).append(report.getVoyages().size() == 1 ? " voyage" : " voyages").append('\n');
        for (ReportData.VoyageSection v : report.getVoyages()) {
            out.append('\n');
            voyage(out, v);
        }
        return out.toString();
    }

    private static void voyage(StringBuilder out, ReportData.VoyageSection v) {
        out.append("Voyage ").append(v.getVoyageId()).append(" - ").append(v.getVessel()).append('\n');
        out.append("  From ").append(text(v.getOrigin())).append(" to ").append(text(v.getDestination()))
                .append(", status ").append(text(v.getStatus())).append('\n');
        out.append("  Departure ").append(time(v.getDepartureTime())).append(", arrival ").append(time(v.getEta()))
                .append('\n');
        out.append("  Distance ").append(v.getDistanceNm() == null ? "unknown" : MapFormat.distance(v.getDistanceNm()))
                .append(", estimated fuel ").append(v.getEstFuelT() == null ? "unknown" : MapFormat.fuel(v.getEstFuelT()))
                .append(", fuel check ").append(fuelCheck(v.getFuelSufficient())).append('\n');
        List<double[]> route = v.getRoute();
        if (route.isEmpty()) {
            out.append("  Route: none\n");
        } else {
            out.append("  Route (").append(route.size()).append(" points): ");
            for (int i = 0; i < route.size(); i++) {
                if (i > 0) {
                    out.append(" -> ");
                }
                out.append(MapFormat.position(new GeoPoint(route.get(i)[0], route.get(i)[1])));
            }
            out.append('\n');
        }
        lines(out, "Alerts", v.getAlerts());
        lines(out, "Incidents", v.getIncidents());
    }

    private static void lines(StringBuilder out, String heading, List<String> lines) {
        if (lines.isEmpty()) {
            out.append("  ").append(heading).append(": ").append(NONE).append('\n');
            return;
        }
        out.append("  ").append(heading).append(":\n");
        for (String line : lines) {
            out.append("    - ").append(line).append('\n');
        }
    }

    private static String fuelCheck(Boolean sufficient) {
        if (sufficient == null) {
            return "not done";
        }
        return sufficient ? "sufficient" : "not sufficient";
    }

    private static String time(LocalDateTime time) {
        return time == null ? "unknown" : TIME.format(time);
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }

    /**
     * Describes a stored report for the list of saved reports.
     *
     * @param type the report type, {@code VOYAGE} or {@code PERIOD}
     * @param parameters the stored parameters, for example {@code from=2026-11-01;to=2026-11-30}
     * @return for example {@code Period report (from=2026-11-01;to=2026-11-30)}
     */
    static String describe(String type, String parameters) {
        String kind = type == null || type.isBlank() ? "Report"
                : type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1).toLowerCase(Locale.ROOT) + " report";
        return parameters == null || parameters.isBlank() ? kind : kind + " (" + parameters + ")";
    }
}
