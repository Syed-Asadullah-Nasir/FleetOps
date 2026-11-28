package com.fleetops.service.fleet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.enums.VesselStatus;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.FleetOpsException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.VesselRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateUnitOfWork;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.auth.AuthService;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The whole import on the real schema (H2), the real repositories and the real data files. */
@Tag("integration")
class FleetImportIntegrationTest {

    private static final File ORIGINAL = new File("data/fleet.json");
    private static final File ADJUSTED = new File("data/fleet_adjusted.json");

    @TempDir
    Path dir;

    private final TestDatabase db = TestDatabase.get();
    private HibernateVesselRepository vessels;
    private HibernatePortRepository ports;
    private JdbcSettingsRepository settings;
    private AuthService auth;
    private User admin;
    private ImportService service;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        vessels = new HibernateVesselRepository(db.sessionFactory());
        ports = new HibernatePortRepository(db.sessionFactory());
        settings = new JdbcSettingsRepository(db.databaseManager());
        admin = new HibernateUserRepository(db.sessionFactory()).save(new User("ada", "h", "Ada", Role.ADMINISTRATOR));
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);
        service = newService(vessels);
    }

    private ImportService newService(VesselRepository vesselRepository) {
        return new ImportService(new HibernateUnitOfWork(db.sessionFactory()), vesselRepository, ports,
                new PositionCheck(settings), auth);
    }

    private static String sha256(File file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath())));
    }

    private File adjustedWith(String from, String to) throws IOException {
        String json = Files.readString(ADJUSTED.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains(from), "test setup: " + from);
        Path copy = dir.resolve("fleet_test.json");
        Files.writeString(copy, json.replace(from, to), StandardCharsets.UTF_8);
        return copy.toFile();
    }

    @Test
    void theOriginalFileIsRejectedLeavesTheDatabaseEmptyAndIsNotChanged() throws Exception {
        String before = sha256(ORIGINAL);

        ValidationException e = assertThrows(ValidationException.class, () -> service.importFleet(ORIGINAL, "skip"));

        assertTrue(e.getMessage().contains("degenerate spike"), e.getMessage());
        assertTrue(e.getMessage().contains("point 18 [26.45, 56.45]"), e.getMessage());
        assertEquals(0, db.countUnchecked("navigable_area"));
        assertEquals(0, db.countUnchecked("ports"));
        assertEquals(0, db.countUnchecked("vessels"));
        assertEquals(before, sha256(ORIGINAL));
        assertEquals("0364093e22682bd21a3feafb1170e48c923a04ffe48172ca544799c1b8b4da37", before,
                "the TA's file is byte-for-byte the committed original");
    }

    @Test
    void theAdjustedFileIsImportedCompletely() throws Exception {
        String before = sha256(ADJUSTED);

        String summary = service.importFleet(ADJUSTED, "skip");

        assertEquals(1, db.countUnchecked("navigable_area"));
        assertEquals(10, db.countUnchecked("ports"));
        assertEquals(15, db.countUnchecked("vessels"));
        assertEquals(27, ports.getNavigableArea().getVertices().size());
        assertTrue(ports.getNavigableArea().contains(new GeoPoint(26.0, 54.0)));
        Vessel gharial = vessels.findByCode("MV-7");
        assertEquals("Gharial", gharial.getName());
        assertEquals(750.0, gharial.getFuelCurrentT());
        assertEquals(VesselStatus.IDLE, gharial.getStatus());
        assertNull(gharial.getFuelBurnPerNm());
        assertNull(gharial.getFuelCapacityT());
        assertEquals("Muscat", ports.findByCode("MCT-1").getName());
        assertEquals(new GeoPoint(23.92, 58.58), ports.findByCode("MCT-1").getLocation());
        assertTrue(summary.contains("(tolerance 0.50 NM): none."), summary);
        assertEquals(List.of(), service.checkPositions(), "every stored position is in the water");
        assertEquals(before, sha256(ADJUSTED), "the adjusted copy is not changed either");
    }

    @Test
    void importingAgainWithSkipChangesNothing() {
        service.importFleet(ADJUSTED, "skip");
        Vessel aurora = vessels.findByCode("MV-1");
        aurora.setFuelCurrentT(1.0);
        vessels.save(aurora);

        String summary = service.importFleet(ADJUSTED, "skip");

        assertTrue(summary.contains("Ports: 0 added, 0 updated, 10 skipped."), summary);
        assertTrue(summary.contains("Vessels: 0 added, 0 updated, 15 skipped."), summary);
        assertEquals(1.0, vessels.findByCode("MV-1").getFuelCurrentT(), "skipped records stay as they are");
        assertEquals(15, db.countUnchecked("vessels"));
    }

    @Test
    void importingAgainWithUpdateRestoresTheFileValues() {
        service.importFleet(ADJUSTED, "skip");
        Vessel aurora = vessels.findByCode("MV-1");
        aurora.setFuelCurrentT(1.0);
        aurora.setFuelBurnPerNm(0.4);
        int versionBefore = vessels.save(aurora).getVersion();

        String summary = service.importFleet(ADJUSTED, "update");

        Vessel updated = vessels.findByCode("MV-1");
        assertEquals(6800.0, updated.getFuelCurrentT());
        assertEquals(0.4, updated.getFuelBurnPerNm(), "the vessel's own burn rate is not in the file and stays");
        assertTrue(updated.getVersion() > versionBefore);
        assertTrue(summary.contains("Vessels: 0 added, 15 updated, 0 skipped."), summary);
        assertTrue(summary.contains("Navigable water: updated, now 27 points."), summary);
        assertEquals(1, db.countUnchecked("navigable_area"));
    }

    @Test
    void aFailureWhileSavingRollsBackTheWholeImport() {
        VesselRepository failing = mock(VesselRepository.class);
        int[] saves = {0};
        when(failing.findAll()).thenReturn(List.of());
        when(failing.save(org.mockito.ArgumentMatchers.any(Vessel.class))).thenAnswer(call -> {
            if (++saves[0] == 10) {
                throw new IllegalStateException("disk full");
            }
            return vessels.save(call.getArgument(0));
        });
        when(failing.findById(org.mockito.ArgumentMatchers.anyInt())).thenReturn(Optional.empty());

        FleetOpsException e = assertThrows(FleetOpsException.class, () -> newService(failing).importFleet(ADJUSTED, "skip"));

        assertTrue(e.getMessage().contains("Nothing was changed"), e.getMessage());
        assertEquals(0, db.countUnchecked("navigable_area"), "the area saved first was rolled back");
        assertEquals(0, db.countUnchecked("ports"), "the ports saved before were rolled back");
        assertEquals(0, db.countUnchecked("vessels"), "the nine vessels saved before were rolled back");
    }

    @Test
    void aVesselOutsideTheWaterIsStoredAsPositionInvalidAndCanBeCorrected() throws Exception {
        File file = adjustedWith("\"position\": [25.70, 53.00]", "\"position\": [28.50, 54.00]");

        service.importFleet(file, "skip");

        Vessel cygnus = vessels.findByCode("MV-3");
        assertEquals(VesselStatus.POSITION_INVALID, cygnus.getStatus());
        assertEquals(1, service.checkPositions().size());
        VesselService vesselService = new VesselService(vessels,
                new com.fleetops.repository.hibernate.HibernateVoyageRepository(db.sessionFactory()),
                new HibernateUserRepository(db.sessionFactory()), ports, new PositionCheck(settings), auth);
        vesselService.updatePosition(cygnus.getVesselId(), new GeoPoint(25.70, 53.00));
        assertEquals(VesselStatus.IDLE, vessels.findByCode("MV-3").getStatus());
        assertEquals(List.of(), service.checkPositions());
    }

    @Test
    void theToleranceSettingInTheDatabaseDecides() throws Exception {
        // 0.30 NM outside the northern shore near Kuwait (measured against the polygon).
        File file = adjustedWith("\"position\": [29.10, 48.80]", "\"position\": [29.773, 48.75]");
        settings.save(new SystemSetting(PositionCheck.TOLERANCE_KEY, "0", admin));

        service.importFleet(file, "skip");
        assertEquals(VesselStatus.POSITION_INVALID, vessels.findByCode("MV-12").getStatus());

        SystemSetting tolerance = settings.get(PositionCheck.TOLERANCE_KEY);
        tolerance.setValue("0.5");
        settings.save(tolerance);
        service.importFleet(file, "update");
        assertEquals(VesselStatus.IDLE, vessels.findByCode("MV-12").getStatus());
    }
}
