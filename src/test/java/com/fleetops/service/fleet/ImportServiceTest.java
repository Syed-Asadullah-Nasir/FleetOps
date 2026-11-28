package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ConcurrentUpdateException;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.PortRepository;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.repository.UnitOfWork;
import com.fleetops.repository.VesselRepository;
import com.fleetops.service.auth.AuthService;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

@Tag("unit")
class ImportServiceTest {

    private static final File ORIGINAL = new File("data/fleet.json");
    private static final File ADJUSTED = new File("data/fleet_adjusted.json");
    private static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);

    @TempDir
    Path dir;

    private VesselRepository vessels;
    private PortRepository ports;
    private SettingsRepository settings;
    private AuthService auth;
    private int transactions;
    private ImportService service;
    private final List<Vessel> storedVessels = new ArrayList<>();

    @BeforeEach
    void setUp() {
        vessels = mock(VesselRepository.class);
        ports = mock(PortRepository.class);
        settings = mock(SettingsRepository.class);
        auth = mock(AuthService.class);
        UnitOfWork unitOfWork = new UnitOfWork() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                transactions++;
                return work.get();
            }

            @Override
            public void afterCommit(Runnable action) {
                action.run();
            }
        };
        service = new ImportService(unitOfWork, vessels, ports, new PositionCheck(settings), auth);
        when(auth.currentUser()).thenReturn(ADMIN);
        when(vessels.findAll()).thenReturn(storedVessels);
        when(vessels.save(any(Vessel.class))).thenAnswer(call -> call.getArgument(0));
        when(ports.save(any(Port.class))).thenAnswer(call -> call.getArgument(0));
    }

    /** A copy of the adjusted file with one text replaced. */
    private File adjustedWith(String from, String to) throws IOException {
        String json = Files.readString(ADJUSTED.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains(from), "test setup: " + from);
        Path copy = dir.resolve("fleet_test.json");
        Files.writeString(copy, json.replace(from, to), StandardCharsets.UTF_8);
        return copy.toFile();
    }

    private List<Vessel> savedVessels() {
        ArgumentCaptor<Vessel> captor = ArgumentCaptor.forClass(Vessel.class);
        verify(vessels, atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    // ----- the real files -----

    @Test
    void theOriginalFileIsRejectedWithBothPolygonProblemsAndNothingIsSaved() throws IOException {
        byte[] before = Files.readAllBytes(ORIGINAL.toPath());

        ValidationException e = assertThrows(ValidationException.class, () -> service.importFleet(ORIGINAL, "skip"));

        assertEquals("file", e.getField());
        assertTrue(e.getMessage().startsWith("Nothing was imported from fleet.json."), e.getMessage());
        assertTrue(e.getMessage().contains("degenerate spike at point 13 [22.00, 60.00]"), e.getMessage());
        assertTrue(e.getMessage().contains("point 18 [26.45, 56.45]"), e.getMessage());
        assertEquals(0, transactions);
        verify(ports, never()).save(any());
        verify(vessels, never()).save(any());
        verify(ports, never()).saveNavigableArea(any());
        assertArrayEquals(before, Files.readAllBytes(ORIGINAL.toPath()), "the original file is never changed");
    }

    @Test
    void theAdjustedFileImportsTheAreaTenPortsAndFifteenVesselsInOneTransaction() {
        String summary = service.importFleet(ADJUSTED, "skip");

        assertEquals(1, transactions);
        ArgumentCaptor<NavigableArea> area = ArgumentCaptor.forClass(NavigableArea.class);
        verify(ports).saveNavigableArea(area.capture());
        assertEquals("Strait of Hormuz Crisis", area.getValue().getName());
        assertEquals(27, area.getValue().getVertices().size(), "28 points in the file minus the closing point");
        verify(ports, times(10)).save(any(Port.class));
        List<Vessel> saved = savedVessels();
        assertEquals(15, saved.size());
        Vessel gharial = saved.stream().filter(v -> v.getCode().equals("MV-7")).findFirst().orElseThrow();
        assertEquals("Gharial", gharial.getName());
        assertEquals(750.0, gharial.getFuelCurrentT());
        assertEquals("crude oil", gharial.getCargoType());
        assertEquals(new GeoPoint(26.50, 53.50), gharial.getPosition());
        assertNull(gharial.getFuelCapacityT(), "the file has no capacity");
        assertNull(gharial.getFuelBurnPerNm(), "the system default burn rate applies");
        assertTrue(saved.stream().allMatch(v -> v.getStatus() == VesselStatus.IDLE));
        assertTrue(summary.contains("Navigable water: imported with 27 points."), summary);
        assertTrue(summary.contains("Ports: 10 added, 0 updated, 0 skipped."), summary);
        assertTrue(summary.contains("Vessels: 15 added, 0 updated, 0 skipped."), summary);
        assertTrue(summary.contains("(tolerance 0.50 NM): none."), summary);
        assertTrue(summary.contains("destinations in the file are not imported"), summary);
    }

    @Test
    void importedPortsKeepTheirIdNameAndPositionAndHaveNoCountry() {
        service.importFleet(ADJUSTED, "skip");

        ArgumentCaptor<Port> captor = ArgumentCaptor.forClass(Port.class);
        verify(ports, times(10)).save(captor.capture());
        Port kuwait = captor.getAllValues().get(0);
        assertEquals("KWT-1", kuwait.getCode());
        assertEquals("Kuwait City", kuwait.getName());
        assertEquals(new GeoPoint(29.48, 48.34), kuwait.getLocation());
        assertNull(kuwait.getCountry());
    }

    // ----- positions (FR-14, FR-71) -----

    @Test
    void aVesselOnLandIsImportedAsPositionInvalidAndListed() throws IOException {
        File file = adjustedWith("\"position\": [25.70, 53.00]", "\"position\": [28.50, 54.00]");

        String summary = service.importFleet(file, "skip");

        Vessel cygnus = savedVessels().stream().filter(v -> v.getCode().equals("MV-3")).findFirst().orElseThrow();
        assertEquals(VesselStatus.POSITION_INVALID, cygnus.getStatus());
        assertTrue(summary.contains("Positions outside the navigable water (tolerance 0.50 NM): 1"), summary);
        assertTrue(summary.contains("Vessel MV-3 Cygnus [28.5, 54.0] is"), summary);
        assertTrue(summary.contains("NM outside the navigable water: marked Position Invalid."), summary);
    }

    @Test
    void aPortOutsideTheWaterIsImportedAndListed() throws IOException {
        File file = adjustedWith("\"position\": [25.46, 51.95]", "\"position\": [24.00, 52.00]");

        String summary = service.importFleet(file, "skip");

        verify(ports, times(10)).save(any(Port.class));
        assertTrue(summary.contains("Port DOH-1 Doha [24.0, 52.0] is"), summary);
        assertTrue(summary.contains(": 1\n"), summary);
    }

    @Test
    void theToleranceComesFromTheSettings() throws IOException {
        // 0.30 NM outside the northern shore of the Gulf near Kuwait (measured against the polygon).
        File file = adjustedWith("\"position\": [29.10, 48.80]", "\"position\": [29.773, 48.75]");
        when(settings.get(PositionCheck.TOLERANCE_KEY)).thenReturn(new SystemSetting(PositionCheck.TOLERANCE_KEY, "0.1", ADMIN));

        String strict = service.importFleet(file, "skip");
        when(settings.get(PositionCheck.TOLERANCE_KEY)).thenReturn(new SystemSetting(PositionCheck.TOLERANCE_KEY, "0.5", ADMIN));
        String relaxed = service.importFleet(file, "skip");

        assertTrue(strict.contains("(tolerance 0.10 NM): 1"), strict);
        assertTrue(strict.contains("Vessel MV-12 Lotus [29.773, 48.75] is 0.30 NM outside"), strict);
        assertTrue(relaxed.contains("(tolerance 0.50 NM): none."), relaxed);
    }

    @Test
    void anInvalidToleranceSettingStopsTheImportBeforeAnythingIsWritten() {
        when(settings.get(PositionCheck.TOLERANCE_KEY)).thenReturn(new SystemSetting(PositionCheck.TOLERANCE_KEY, "far", ADMIN));

        assertThrows(ValidationException.class, () -> service.importFleet(ADJUSTED, "skip"));
        assertEquals(0, transactions);
    }

    // ----- duplicates (FR-86) -----

    @Test
    void existingIdsAreSkippedAndTheStoredAreaIsKept() {
        Port kuwait = new Port("KWT-1", "Kuwait City", "Kuwait", new GeoPoint(29.48, 48.34));
        Vessel aurora = new Vessel("MV-1", "Aurora", "crude oil", 9000, 6800, 0.2, 14, new GeoPoint(26.55, 56.20));
        storedVessels.add(aurora);
        when(ports.findByCode("KWT-1")).thenReturn(kuwait);
        when(ports.findByName("Kuwait City")).thenReturn(kuwait);
        when(vessels.findByCode("MV-1")).thenReturn(aurora);
        when(ports.getNavigableArea()).thenReturn(new NavigableArea("Old",
                List.of(new GeoPoint(20, 45), new GeoPoint(20, 62), new GeoPoint(31, 62), new GeoPoint(31, 45))));

        String summary = service.importFleet(ADJUSTED, " SKIP ");

        verify(ports, never()).saveNavigableArea(any());
        verify(ports, never()).save(kuwait);
        verify(vessels, never()).save(aurora);
        verify(ports, times(9)).save(any(Port.class));
        assertEquals(14, savedVessels().size());
        assertTrue(summary.contains("Navigable water: kept the stored one"), summary);
        assertTrue(summary.contains("Ports: 9 added, 0 updated, 1 skipped."), summary);
        assertTrue(summary.contains("Vessels: 14 added, 0 updated, 1 skipped."), summary);
    }

    @Test
    void existingIdsAreUpdatedButCapacityBurnRateAndVoyageStatusAreKept() {
        Port kuwait = new Port("KWT-1", "Old Kuwait", "Kuwait", new GeoPoint(29.40, 48.30));
        kuwait.setPortId(5);
        Vessel aurora = new Vessel("MV-1", "Aurora", "old cargo", 9000, 10, 0.2, 5, new GeoPoint(26.55, 56.20));
        aurora.setVesselId(1);
        aurora.setStatus(VesselStatus.ON_VOYAGE);
        Vessel borealis = new Vessel("MV-2", "Borealis", "containers", 9000, 10, 0.2, 5, new GeoPoint(25.50, 57.20));
        borealis.setVesselId(2);
        borealis.setStatus(VesselStatus.POSITION_INVALID);
        storedVessels.add(aurora);
        storedVessels.add(borealis);
        when(ports.findByCode("KWT-1")).thenReturn(kuwait);
        when(vessels.findByCode("MV-1")).thenReturn(aurora);
        when(vessels.findByCode("MV-2")).thenReturn(borealis);
        NavigableArea stored = new NavigableArea("Old", List.of(new GeoPoint(20, 45), new GeoPoint(20, 62), new GeoPoint(31, 62)));
        when(ports.getNavigableArea()).thenReturn(stored);

        String summary = service.importFleet(ADJUSTED, "update");

        assertEquals("Kuwait City", kuwait.getName());
        assertEquals(new GeoPoint(29.48, 48.34), kuwait.getLocation());
        assertEquals("Kuwait", kuwait.getCountry(), "the file has no country, so the stored one stays");
        assertEquals("crude oil", aurora.getCargoType());
        assertEquals(6800.0, aurora.getFuelCurrentT());
        assertEquals(9000.0, aurora.getFuelCapacityT());
        assertEquals(0.2, aurora.getFuelBurnPerNm());
        assertEquals(VesselStatus.ON_VOYAGE, aurora.getStatus(), "a voyage status is kept");
        assertEquals(VesselStatus.IDLE, borealis.getStatus(), "a corrected position makes the vessel idle");
        verify(ports).saveNavigableArea(stored);
        assertEquals(27, stored.getVertices().size());
        assertEquals("Strait of Hormuz Crisis", stored.getName());
        assertTrue(summary.contains("Navigable water: updated, now 27 points."), summary);
        assertTrue(summary.contains("Ports: 9 added, 1 updated, 0 skipped."), summary);
        assertTrue(summary.contains("Vessels: 13 added, 2 updated, 0 skipped."), summary);
        assertTrue(summary.contains("(existing records: update)"), summary);
    }

    @Test
    void aNameThatBelongsToAnotherIdIsAProblemAndNothingIsSaved() {
        when(ports.findByName("Muscat")).thenReturn(new Port("MCT-9", "Muscat", null, new GeoPoint(23.92, 58.58)));
        storedVessels.add(new Vessel("XX-1", "Aurora", "oil", 1, 1, 1, 1, new GeoPoint(25, 55)));

        ValidationException e = assertThrows(ValidationException.class, () -> service.importFleet(ADJUSTED, "update"));

        assertTrue(e.getMessage().contains("Port MCT-1: the name Muscat already belongs to port MCT-9"), e.getMessage());
        assertTrue(e.getMessage().contains("Vessel MV-1: the name Aurora already belongs to vessel XX-1"), e.getMessage());
        assertEquals(0, transactions);
    }

    @Test
    void anInvalidDuplicateChoiceIsRejected() {
        for (String choice : new String[] {null, "", "replace"}) {
            ValidationException e = assertThrows(ValidationException.class, () -> service.importFleet(ADJUSTED, choice));
            assertEquals("onDuplicate", e.getField());
        }
        assertEquals(0, transactions);
    }

    // ----- errors while saving -----

    @Test
    void aDatabaseErrorWhileSavingIsReportedAndNothingCountsAsImported() {
        int[] calls = {0};
        when(vessels.save(any(Vessel.class))).thenAnswer(call -> {
            if (++calls[0] == 5) {
                throw new IllegalStateException("connection lost");
            }
            return call.getArgument(0);
        });

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> service.importFleet(ADJUSTED, "skip"));

        assertTrue(e.getMessage().contains("Nothing was changed"), e.getMessage());
        assertTrue(e.getCause() instanceof IllegalStateException);
    }

    @Test
    void aConcurrentUpdateIsPassedOnUnchanged() {
        ConcurrentUpdateException conflict = new ConcurrentUpdateException("navigable area");
        when(ports.saveNavigableArea(any())).thenThrow(conflict);

        assertSame(conflict, assertThrows(ConcurrentUpdateException.class, () -> service.importFleet(ADJUSTED, "skip")));
    }

    @Test
    void aFileWithProblemsInTheRecordsListsThemAll() throws IOException {
        File file = adjustedWith("\"speed\": 14,\n      \"heading\": 105", "\"speed\": -3,\n      \"heading\": 400");

        ValidationException e = assertThrows(ValidationException.class, () -> service.importFleet(file, "skip"));

        assertTrue(e.getMessage().contains("Vessel 1 (MV-1): speed must be from 0"), e.getMessage());
        assertTrue(e.getMessage().contains("Vessel 1 (MV-1): heading must be from 0 to 360"), e.getMessage());
        assertEquals(0, transactions);
    }

    @Test
    void aMissingFileIsReported() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> service.importFleet(dir.resolve("missing.json").toFile(), "skip"));

        assertTrue(e.getMessage().contains("cannot be read"), e.getMessage());
    }

    // ----- roles (NFR-11) -----

    @Test
    void onlyAnAdministratorMayImportOrCheck() {
        when(auth.currentUser()).thenReturn(new User("dina", "h", "Dina", Role.DISPATCHER));
        assertThrows(AccessDeniedException.class, () -> service.importFleet(ADJUSTED, "skip"));
        assertThrows(AccessDeniedException.class, service::checkPositions);
        assertThrows(AccessDeniedException.class, () -> service.validatePolygon(new NavigableArea()));
        when(auth.currentUser()).thenReturn(null);
        assertThrows(AuthenticationException.class, () -> service.importFleet(ADJUSTED, "skip"));
        assertEquals(0, transactions);
    }

    // ----- validatePolygon and checkPositions -----

    @Test
    void validatePolygonAcceptsAGoodAreaAndListsTheProblemsOfABadOne() {
        service.validatePolygon(new NavigableArea("Ok", List.of(new GeoPoint(0, 0), new GeoPoint(0, 2), new GeoPoint(2, 2))));
        NavigableArea bowTie = new NavigableArea("Bad",
                List.of(new GeoPoint(0, 0), new GeoPoint(0, 2), new GeoPoint(2, 0), new GeoPoint(2, 2)));

        ValidationException e = assertThrows(ValidationException.class, () -> service.validatePolygon(bowTie));

        assertEquals("navigableWater", e.getField());
        assertTrue(e.getMessage().contains("cross"), e.getMessage());
    }

    @Test
    void checkPositionsListsStoredPortsAndVesselsOutsideTheWater() {
        when(ports.getNavigableArea()).thenReturn(new NavigableArea("Water",
                List.of(new GeoPoint(24, 51), new GeoPoint(24, 57), new GeoPoint(27, 57), new GeoPoint(27, 51))));
        when(ports.findAll()).thenReturn(List.of(new Port("P-1", "Inside", null, new GeoPoint(25, 54)),
                new Port("P-2", "Outside", null, new GeoPoint(28, 54))));
        storedVessels.add(new Vessel("MV-1", "Inside", "oil", 1, 1, 1, 1, new GeoPoint(25, 55)));
        storedVessels.add(new Vessel("MV-2", "Lost", "oil", 1, 1, 1, 1, new GeoPoint(23, 54)));

        List<String> outside = service.checkPositions();

        assertEquals(2, outside.size(), outside.toString());
        assertTrue(outside.get(0).startsWith("Port P-2 Outside [28.0, 54.0] is 60.00 NM outside"), outside.get(0));
        assertTrue(outside.get(1).startsWith("Vessel MV-2 Lost [23.0, 54.0] is 60.00 NM outside"), outside.get(1));
    }

    @Test
    void checkPositionsWithoutNavigableWaterSaysSo() {
        assertEquals(List.of("No navigable water has been imported yet, so positions cannot be checked."),
                service.checkPositions());
    }

    @Test
    void constructorArgumentsAreRequired() {
        PositionCheck check = new PositionCheck(settings);
        UnitOfWork unit = mock(UnitOfWork.class);
        assertThrows(NullPointerException.class, () -> new ImportService(null, vessels, ports, check, auth));
        assertThrows(NullPointerException.class, () -> new ImportService(unit, null, ports, check, auth));
        assertThrows(NullPointerException.class, () -> new ImportService(unit, vessels, null, check, auth));
        assertThrows(NullPointerException.class, () -> new ImportService(unit, vessels, ports, null, auth));
        assertThrows(NullPointerException.class, () -> new ImportService(unit, vessels, ports, check, null));
        assertThrows(NullPointerException.class, () -> service.importFleet(null, "skip"));
        assertThrows(NullPointerException.class, () -> service.validatePolygon(null));
    }
}
