package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.ReportData;
import com.fleetops.ui.map.MapFormat;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ReportTextTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 9, 30);

    @Test
    void aVoyageReportShowsVesselRouteDistanceFuelAlertsAndIncidents() {
        ReportData.VoyageSection section = new ReportData.VoyageSection(12, "MV-3 Cygnus", "Doha", "Muscat", "IN_TRANSIT",
                AT, AT.plusHours(20), 412.5, 206.3, Boolean.FALSE,
                List.of(new double[] {25.3, 51.5}, new double[] {23.6, 58.6}),
                List.of("CRITICAL NO_ROUTE: blocked"), List.of());
        ReportData report = new ReportData("VOYAGE", "voyageId=12", "Voyage report: voyage 12", AT, "Ada Admin", null,
                List.of(section));

        String text = ReportText.format(report);

        assertTrue(text.startsWith("Voyage report: voyage 12\nGenerated 2026-11-18 09:30 by Ada Admin\n"), text);
        assertTrue(text.contains("Voyage 12 - MV-3 Cygnus"), text);
        assertTrue(text.contains("From Doha to Muscat, status IN_TRANSIT"), text);
        assertTrue(text.contains("fuel check not sufficient"), text);
        assertTrue(text.contains(MapFormat.position(new GeoPoint(25.3, 51.5)) + " -> "
                + MapFormat.position(new GeoPoint(23.6, 58.6))), text);
        assertTrue(text.contains("    - CRITICAL NO_ROUTE: blocked"), text);
        assertTrue(text.contains("  Incidents: none"), text);
    }

    @Test
    void aPeriodWithoutVoyagesShowsTheNoDataMessage() {
        ReportData report = new ReportData("PERIOD", "from=2026-01-01;to=2026-01-31", "Period report", AT, "Ada Admin",
                "There is no data: no voyage departed from 2026-01-01 to 2026-01-31.", List.of());

        String text = ReportText.format(report);

        assertTrue(text.contains("There is no data: no voyage departed from 2026-01-01 to 2026-01-31."), text);
        assertFalse(text.contains("Voyage "), text);
    }

    @Test
    void missingValuesAreShownAsUnknown() {
        ReportData.VoyageSection section = new ReportData.VoyageSection(3, "MV-1 A", null, "Muscat", "PLANNED",
                null, null, null, null, null, List.of(), List.of(), List.of());
        String text = ReportText.format(new ReportData("VOYAGE", "voyageId=3", "Voyage report", AT, null, null,
                List.of(section)));

        assertTrue(text.contains("From unknown to Muscat"), text);
        assertTrue(text.contains("Distance unknown, estimated fuel unknown, fuel check not done"), text);
        assertTrue(text.contains("Route: none"), text);
    }

    @Test
    void savedReportsAreDescribedByTypeAndParameters() {
        assertEquals("Period report (from=2026-11-01;to=2026-11-30)",
                ReportText.describe("PERIOD", "from=2026-11-01;to=2026-11-30"));
        assertEquals("Voyage report", ReportText.describe("VOYAGE", null));
        assertEquals("Report", ReportText.describe(null, ""));
    }
}
