package com.fleetops.service.admin;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.domain.model.Waypoint;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.auth.AuthService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests of {@link ReportService} with in-memory repositories (FR-61, FR-62, FR-65, FR-88, NFR-11, NFR-24). */
@Tag("unit")
class ReportServiceTest {

    private static final User DISPATCHER = saved(new User("dina", "h", "Dina Dispatcher", Role.DISPATCHER), 2);
    private static final User ADMIN = saved(new User("ada", "h", "Ada Admin", Role.ADMINISTRATOR), 1);
    private static final User OPERATOR = saved(new User("omar", "h", "Omar Operator", Role.VESSEL_OPERATOR), 3);

    private final FakeVoyageRepository voyageStore = new FakeVoyageRepository();
    private final FakeAlertRepository alertStore = new FakeAlertRepository();
    private final FakeIncidentRepository incidentStore = new FakeIncidentRepository();
    private final FakeReportRepository reports = new FakeReportRepository();
    private final AuthService auth = mock(AuthService.class);
    private ReportService service;
    private Voyage first;
    private Voyage second;

    private static User saved(User user, int id) {
        user.setUserId(id);
        return user;
    }

    @BeforeEach
    void setUp() {
        when(auth.currentUser()).thenReturn(DISPATCHER);
        service = new ReportService(reports, voyageStore, alertStore, incidentStore, auth);

        Vessel vessel = new Vessel("MV-1", "Aurora", "Container", 9000, 5000, 0.5, 14, new GeoPoint(25, 55));
        vessel.setVesselId(1);
        Port kuwait = new Port("KWT-1", "Kuwait", null, new GeoPoint(29.3, 48.1));
        Port dubai = new Port("DXB-1", "Dubai", null, new GeoPoint(25.2, 55.3));
        first = new Voyage(vessel, kuwait, dubai, DISPATCHER, LocalDateTime.of(2026, 11, 10, 8, 0));
        second = new Voyage(vessel, dubai, kuwait, DISPATCHER, LocalDateTime.of(2026, 11, 20, 23, 59));
        first.setDistanceNm(412.5);
        first.setEstFuelT(206.25);
        first.setFuelSufficient(true);
        first.setEta(LocalDateTime.of(2026, 11, 11, 14, 0));
        first.getRoute().add(new Waypoint(1, new GeoPoint(27, 51), false));
        first.getRoute().add(new Waypoint(0, new GeoPoint(29.3, 48.1), false));
        voyageStore.save(first);
        voyageStore.save(second);

        Alert alert = new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Fuel is low", vessel);
        alert.setVoyage(first);
        alert.setCreatedAt(LocalDateTime.of(2026, 11, 10, 9, 0));
        alertStore.save(alert);
        Alert withoutVoyage = new Alert(AlertType.INCIDENT, AlertSeverity.WARNING, "not on a voyage", vessel);
        withoutVoyage.setCreatedAt(LocalDateTime.of(2026, 11, 10, 9, 0));
        alertStore.save(withoutVoyage);
        Incident incident = new Incident(vessel, first, OPERATOR, IncidentType.MECHANICAL, "Engine noise",
                new GeoPoint(26, 52), IncidentSeverity.MEDIUM);
        incident.setReportedAt(LocalDateTime.of(2026, 11, 10, 10, 0));
        incidentStore.save(incident);
    }

    private static Map<String, String> voyageParams(int id) {
        return Map.of(ReportService.PARAM_VOYAGE_ID, String.valueOf(id));
    }

    private static Map<String, String> period(String from, String to) {
        return Map.of(ReportService.PARAM_FROM, from, ReportService.PARAM_TO, to);
    }

    // --- generating ----------------------------------------------------------------------------------

    @Test
    void voyageReportShowsVesselRouteDistanceFuelAlertsAndIncidents() {
        Report report = service.generate(ReportService.TYPE_VOYAGE, voyageParams(first.getVoyageId()));

        assertEquals("VOYAGE", report.getReportType());
        assertEquals("voyageId=" + first.getVoyageId(), report.getParameters());
        assertEquals(DISPATCHER, report.getGeneratedBy());
        ReportData data = service.open(report);
        assertFalse(data.isNoData());
        assertEquals("Dina Dispatcher", data.getGeneratedBy());
        ReportData.VoyageSection section = data.getVoyages().get(0);
        assertEquals("MV-1 Aurora", section.getVessel());
        assertEquals("Kuwait", section.getOrigin());
        assertEquals("Dubai", section.getDestination());
        assertEquals(412.5, section.getDistanceNm());
        assertEquals(206.25, section.getEstFuelT());
        assertEquals(Boolean.TRUE, section.getFuelSufficient());
        assertArrayEquals(new double[] {29.3, 48.1}, section.getRoute().get(0), "route is in travel order");
        assertArrayEquals(new double[] {27, 51}, section.getRoute().get(1));
        assertEquals(1, section.getAlerts().size());
        assertTrue(section.getAlerts().get(0).contains("LOW_FUEL"));
        assertTrue(section.getAlerts().get(0).contains("Fuel is low"));
        assertEquals(1, section.getIncidents().size());
        assertTrue(section.getIncidents().get(0).contains("Engine noise"));
        assertEquals(0, reports.writes, "generating does not store the report");
    }

    @Test
    void aVoyagePlannedFromTheVesselsPositionIsReportedWithThatPositionAsOrigin() {
        Voyage fromSea = new Voyage(first.getVessel(), null, first.getDestination(), DISPATCHER,
                LocalDateTime.of(2026, 11, 15, 6, 0));
        fromSea.setOriginPoint(new GeoPoint(26.5, 53.25));
        voyageStore.save(fromSea);
        Voyage noPoint = new Voyage(first.getVessel(), null, first.getDestination(), DISPATCHER,
                LocalDateTime.of(2026, 11, 16, 6, 0));
        voyageStore.save(noPoint);

        ReportData single = service.open(service.generate(ReportService.TYPE_VOYAGE, voyageParams(fromSea.getVoyageId())));
        ReportData whole = service.open(service.generate(ReportService.TYPE_PERIOD, period("2026-11-01", "2026-11-30")));

        assertEquals("Current position [26.50, 53.25]", single.getVoyages().get(0).getOrigin());
        assertEquals(4, whole.getVoyages().size(), "the period report includes the voyages from sea");
        assertTrue(whole.getVoyages().stream().anyMatch(s -> "Current position".equals(s.getOrigin())),
                "a voyage without a stored start point still gets an origin");
    }

    @Test
    void voyageWithoutAlertsOrIncidentsHasEmptyLists() {
        ReportData data = service.open(service.generate(ReportService.TYPE_VOYAGE, voyageParams(second.getVoyageId())));
        assertTrue(data.getVoyages().get(0).getAlerts().isEmpty());
        assertTrue(data.getVoyages().get(0).getIncidents().isEmpty());
        assertTrue(data.getVoyages().get(0).getRoute().isEmpty());
    }

    @Test
    void administratorMayAlsoGenerate() {
        when(auth.currentUser()).thenReturn(ADMIN);
        assertEquals(ADMIN, service.generate(ReportService.TYPE_VOYAGE, voyageParams(1)).getGeneratedBy());
    }

    @Test
    void periodReportIncludesBothEndDaysAndSkipsOtherVoyages() {
        // first departs 2026-11-10 08:00, second 2026-11-20 23:59
        ReportData data = service.open(service.generate(ReportService.TYPE_PERIOD, period("2026-11-10", "2026-11-20")));
        assertEquals(2, data.getVoyages().size());
        assertEquals(first.getVoyageId(), data.getVoyages().get(0).getVoyageId(), "ordered by departure");
        assertTrue(data.getMessage().startsWith("2 voyages departed"));

        ReportData onlyFirst = service.open(service.generate(ReportService.TYPE_PERIOD, period("2026-11-10", "2026-11-19")));
        assertEquals(1, onlyFirst.getVoyages().size());
        assertTrue(onlyFirst.getMessage().startsWith("1 voyage departed"));

        ReportData oneDay = service.open(service.generate(ReportService.TYPE_PERIOD, period("2026-11-20", "2026-11-20")));
        assertEquals(second.getVoyageId(), oneDay.getVoyages().get(0).getVoyageId());
    }

    @Test
    void voyageWithoutDepartureTimeIsNotInAPeriod() {
        Voyage open = new Voyage(first.getVessel(), first.getOrigin(), first.getDestination(), DISPATCHER, null);
        voyageStore.save(open);
        ReportData data = service.open(service.generate(ReportService.TYPE_PERIOD, period("2026-01-01", "2026-12-31")));
        assertEquals(2, data.getVoyages().size());
    }

    @Test
    void periodWithoutVoyagesGivesANoDataReportNotAnError() {
        Report report = service.generate(ReportService.TYPE_PERIOD, period("2025-01-01", "2025-01-31"));

        assertNotNull(report.getPayload());
        assertTrue(report.getPayload().length > 0);
        ReportData data = service.open(report);
        assertTrue(data.isNoData());
        assertTrue(data.getVoyages().isEmpty());
        assertEquals("There is no data: no voyage departed from 2025-01-01 to 2025-01-31.", data.getMessage());
        service.saveReport(report);
        assertEquals(1, reports.items.size());
    }

    @Test
    void periodStartAfterEndIsRejectedWithAClearMessage() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_PERIOD, period("2026-11-21", "2026-11-20")));
        assertEquals("The start date must not be after the end date.", e.getMessage());
        assertEquals(ReportService.PARAM_FROM, e.getField());
        assertEquals(0, reports.writes);
    }

    @Test
    void missingOrBadParametersAreRejected() {
        assertThrows(ValidationException.class, () -> service.generate(null, Map.of()));
        assertThrows(ValidationException.class, () -> service.generate("YEARLY", Map.of()));
        assertThrows(ValidationException.class, () -> service.generate(ReportService.TYPE_VOYAGE, null));
        assertThrows(ValidationException.class, () -> service.generate(ReportService.TYPE_VOYAGE, voyageParams(99)));
        assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_VOYAGE, Map.of(ReportService.PARAM_VOYAGE_ID, "abc")));
        assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_VOYAGE, Map.of(ReportService.PARAM_VOYAGE_ID, " ")));
        assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_PERIOD, Map.of(ReportService.PARAM_FROM, "2026-11-01")));
        assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_PERIOD, period("2026-11-01", "31.11.2026")));
        assertThrows(ValidationException.class,
                () -> service.generate(ReportService.TYPE_PERIOD, period("2026-02-30", "2026-03-01")));
    }

    // --- storing -------------------------------------------------------------------------------------

    @Test
    void savedReportCanBeLoadedListedAndOpened() {
        Report r1 = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        r1.setGeneratedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        Report r2 = service.generate(ReportService.TYPE_VOYAGE, voyageParams(2));
        r2.setGeneratedAt(LocalDateTime.of(2026, 11, 2, 10, 0));
        service.saveReport(r1);
        service.saveReport(r2);

        assertTrue(r1.getReportId() > 0);
        assertEquals(List.of(r2, r1), service.listReports(), "newest first");
        Report loaded = service.loadReport(r1.getReportId());
        assertEquals("MV-1 Aurora", service.open(loaded).getVoyages().get(0).getVessel());
    }

    @Test
    void reportWithoutContentIsNotSaved() {
        Report empty = new Report("VOYAGE", DISPATCHER, null, new byte[0]);
        assertThrows(ValidationException.class, () -> service.saveReport(empty));
        assertThrows(ValidationException.class, () -> service.saveReport(new Report("VOYAGE", DISPATCHER, null, null)));
        assertEquals(0, reports.writes);
    }

    @Test
    void loadingAMissingReportGivesAMessage() {
        ValidationException e = assertThrows(ValidationException.class, () -> service.loadReport(42));
        assertTrue(e.getMessage().contains("no longer exists"));
    }

    @Test
    void openingADamagedStoredReportIsRejected() {
        Report damaged = new Report("VOYAGE", DISPATCHER, null, new byte[] {1, 2, 3});
        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.open(damaged));
        assertTrue(e.getMessage().contains("damaged"));
    }

    // --- permissions ---------------------------------------------------------------------------------

    @Test
    void vesselOperatorAndAnonymousUsersHaveNoAccessToReports() {
        Report stored = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        service.saveReport(stored);
        int writes = reports.writes;
        Path file = Path.of("never-written.fleetops");

        for (User user : new User[] {OPERATOR, null}) {
            when(auth.currentUser()).thenReturn(user);
            Class<? extends FleetOpsException> expected =
                    user == null ? AuthenticationException.class : AccessDeniedException.class;
            assertThrows(expected, () -> service.generate(ReportService.TYPE_VOYAGE, voyageParams(1)));
            assertThrows(expected, () -> service.saveReport(stored));
            assertThrows(expected, () -> service.loadReport(stored.getReportId()));
            assertThrows(expected, () -> service.listReports());
            assertThrows(expected, () -> service.open(stored));
            assertThrows(expected, () -> service.exportReport(stored, file));
            assertThrows(expected, () -> service.importReport(file));
        }
        assertEquals(writes, reports.writes);
        assertFalse(Files.exists(file));
    }

    // --- export and import ---------------------------------------------------------------------------

    @Test
    void exportedReportCanBeOpenedFromTheFile(@TempDir Path folder) throws IOException {
        Report report = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        Path file = folder.resolve("voyage-1.fleetops");

        service.exportReport(report, file);
        ReportData data = service.importReport(file);

        assertArrayEquals(report.getPayload(), Files.readAllBytes(file));
        assertEquals("MV-1 Aurora", data.getVoyages().get(0).getVessel());
        assertEquals(0, reports.writes, "opening a file does not store it");
    }

    @Test
    void corruptFileIsRejectedAndNothingChanges(@TempDir Path folder) throws IOException {
        service.saveReport(service.generate(ReportService.TYPE_VOYAGE, voyageParams(1)));
        int writes = reports.writes;
        Path file = folder.resolve("broken.fleetops");
        byte[] content = "this is not a serialized report".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(file, content);

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.importReport(file));

        assertEquals("This report cannot be opened because it is damaged or is not a FleetOps report file. "
                + "Nothing was changed.", e.getMessage());
        assertEquals(writes, reports.writes);
        assertEquals(1, reports.items.size());
        assertArrayEquals(content, Files.readAllBytes(file));
    }

    @Test
    void fileWithAnotherVersionIdIsRejectedAndNothingChanges(@TempDir Path folder) throws IOException {
        Report report = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        Path file = folder.resolve("other-version.fleetops");
        Files.write(file, SerialCodecTest.withOtherVersionId(report.getPayload(), ReportData.class));
        int writes = reports.writes;

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.importReport(file));

        assertEquals("This report was made by an incompatible version of FleetOps and cannot be opened. "
                + "Nothing was changed.", e.getMessage());
        assertEquals(writes, reports.writes);
        assertTrue(reports.items.isEmpty());
    }

    @Test
    void missingFileGivesAClearMessage(@TempDir Path folder) {
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> service.importReport(folder.resolve("missing.fleetops")));
        assertTrue(e.getMessage().startsWith("The report file could not be read."));
    }

    @Test
    void exportToAnUnwritablePlaceFailsWithAMessage(@TempDir Path folder) {
        Report report = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        FleetOpsException e = assertThrows(FleetOpsException.class,
                () -> service.exportReport(report, folder.resolve("no-folder").resolve("r.fleetops")));
        assertTrue(e.getMessage().contains("could not be saved"));
    }

    @Test
    void exportOfAReportWithoutContentIsRejected(@TempDir Path folder) {
        Report empty = new Report("VOYAGE", DISPATCHER, null, null);
        assertThrows(ValidationException.class, () -> service.exportReport(empty, folder.resolve("x.fleetops")));
        assertFalse(Files.exists(folder.resolve("x.fleetops")));
    }

    @Test
    void generatedAtOfReportAndContentAgree() {
        Report report = service.generate(ReportService.TYPE_VOYAGE, voyageParams(1));
        assertEquals(report.getGeneratedAt(), service.open(report).getGeneratedAt());
    }
}
