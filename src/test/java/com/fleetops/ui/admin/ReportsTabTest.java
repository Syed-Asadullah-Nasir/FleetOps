package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.Ui;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class ReportsTabTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 9, 0);

    @Test
    void anEmptyPeriodShowsTheNoDataReport() throws Exception {
        ReportService reports = mock(ReportService.class);
        VoyageService voyages = mock(VoyageService.class);
        when(voyages.listVoyages()).thenReturn(List.of());
        when(reports.listReports()).thenReturn(List.of());
        Report report = new Report("PERIOD", null, "from=2026-01-01;to=2026-01-31", new byte[0]);
        when(reports.generate(eq(ReportService.TYPE_PERIOD), any())).thenReturn(report);
        when(reports.open(report)).thenReturn(new ReportData("PERIOD", "", "Period report", AT, "Ada",
                "There is no data: no voyage departed from 2026-01-01 to 2026-01-31.", List.of()));
        ReportsTab[] tab = new ReportsTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new ReportsTab(reports, voyages);
            tab[0].shown();
            tab[0].choosePeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
            tab[0].generate();
        });

        Ui.waitFor(() -> tab[0].reportText().contains("There is no data"));
        verify(reports).generate(ReportService.TYPE_PERIOD,
                Map.of(ReportService.PARAM_FROM, "2026-01-01", ReportService.PARAM_TO, "2026-01-31"));
    }

    @Test
    void aVoyageIsChosenFromTheListAndAnExportedFileCanBeOpened() throws Exception {
        ReportService reports = mock(ReportService.class);
        VoyageService voyages = mock(VoyageService.class);
        Vessel vessel = new Vessel("MV-3", "Cygnus", "Oil", 1000, 500, 1, 12, new GeoPoint(25, 55));
        Voyage voyage = new Voyage(vessel, new Port("DOH-1", "Doha", null, new GeoPoint(25.3, 51.5)),
                new Port("MCT-1", "Muscat", null, new GeoPoint(23.6, 58.6)),
                new User("dina", "h", "Dina", Role.DISPATCHER), AT);
        voyage.setVoyageId(12);
        when(voyages.listVoyages()).thenReturn(List.of(voyage));
        when(reports.listReports()).thenReturn(List.of());
        when(reports.importReport(Path.of("old.report"))).thenReturn(new ReportData("VOYAGE", "voyageId=12",
                "Voyage report: voyage 12", AT, "Ada", null, List.of()));
        ReportsTab[] tab = new ReportsTab[1];

        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new ReportsTab(reports, voyages);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].voyageCount() == 1);
        assertEquals("12 · MV-3 Cygnus: Doha to Muscat (Planned)", ReportsTab.voyageText(voyage));

        SwingUtilities.invokeAndWait(() -> {
            tab[0].setFileChooser(purpose -> Path.of("old.report"));
            tab[0].openFile();
        });
        Ui.waitFor(() -> tab[0].reportText().startsWith("Voyage report: voyage 12"));
        verify(reports, timeout(5000)).importReport(Path.of("old.report"));
        assertTrue(ReportsTab.withExtension(Path.of("x")).toString().endsWith("x.report"));
    }
}
