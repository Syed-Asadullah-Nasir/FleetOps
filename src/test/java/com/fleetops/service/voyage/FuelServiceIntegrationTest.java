package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.jdbc.JdbcSettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.FleetFile;
import com.fleetops.service.fleet.FleetFileReader;
import com.fleetops.strategy.route.RouteResult;
import com.fleetops.strategy.route.VisibilityGraphRouteStrategy;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** FuelService on the real JDBC settings repository (H2, real schema) and on the TA's fleet data. */
@Tag("integration")
class FuelServiceIntegrationTest {

    private final TestDatabase db = TestDatabase.get();
    private final VisibilityGraphRouteStrategy router = new VisibilityGraphRouteStrategy();
    private JdbcSettingsRepository settings;
    private AuthService auth;
    private FuelService service;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        settings = new JdbcSettingsRepository(db.databaseManager());
        User admin = TestData.saveUser(db.sessionFactory(), "ada", Role.ADMINISTRATOR);
        auth = mock(AuthService.class);
        when(auth.currentUser()).thenReturn(admin);
        service = new FuelService(settings, auth);
    }

    private static FleetFile fleetFile() {
        List<String> problems = new ArrayList<>();
        FleetFile file = new FleetFileReader().read(Path.of("data", "fleet_adjusted.json"), problems);
        assertEquals(List.of(), problems);
        return file;
    }

    private static GeoPoint port(FleetFile file, String code) {
        return file.ports().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow().position();
    }

    private static Vessel vessel(FleetFile.VesselRecord record) {
        Vessel vessel = new Vessel(record.code(), record.name(), record.cargoType(), 10_000, record.fuelT(), 0.5,
                record.speedKnots(), record.position());
        vessel.setFuelBurnPerNm(null);
        return vessel;
    }

    @Test
    void settingsSurviveARestartAndAreChangedInPlace() {
        service.setDefaultBurnPerNm(0.35);
        service.setMinimumReserveT(75);
        service.setMinimumReserveT(80);

        FuelService afterRestart = new FuelService(new JdbcSettingsRepository(db.databaseManager()), auth);

        assertEquals(0.35, afterRestart.defaultBurnPerNm());
        assertEquals(80.0, afterRestart.minimumReserveT());
        assertEquals(2, db.countUnchecked("system_settings"), "one row per setting");
        assertEquals("ada", settings.get(FuelService.RESERVE_KEY).getUpdatedBy().getUsername());
    }

    @Test
    void aCorruptStoredSettingIsReportedInsteadOfBeingUsed() {
        settings.save(new SystemSetting(FuelService.BURN_KEY, "oops", auth.currentUser()));

        assertThrows(ValidationException.class, () -> service.defaultBurnPerNm());
    }

    @Test
    void mv7GharialRunsShortOnTheLongKuwaitToMuscatVoyageButNotOnShortOnes() {
        FleetFile file = fleetFile();
        NavigableArea water = new NavigableArea("Gulf", file.water());
        FleetFile.VesselRecord mv7 = file.vessels().stream().filter(v -> v.fuelT() == 750).findFirst().orElseThrow();
        Vessel gharial = vessel(mv7);
        RouteResult kuwaitToMuscat = router.findRoute(port(file, "KWT-1"), port(file, "MCT-1"), water, List.of());

        FuelCheck check = service.check(kuwaitToMuscat, gharial);

        assertEquals("MV-7", mv7.code());
        assertTrue(kuwaitToMuscat.getDistanceNm() > 650, "the routed distance is " + kuwaitToMuscat.getDistanceNm());
        assertEquals(kuwaitToMuscat.getDistanceNm(), check.estimateT(), 1e-9, "default burn rate 1 t/NM");
        assertFalse(check.isSufficient());
        assertEquals(kuwaitToMuscat.getDistanceNm() + 100 - 750, check.shortfallT(), 1e-9);
        RouteResult shortHop = router.findRoute(port(file, "AUH-1"), port(file, "DXB-1"), water, List.of());
        assertTrue(service.isSufficient(shortHop, gharial));
    }

    @Test
    void fromItsOwnPositionMv7ReachesEveryPortAtTheDefaultsButNotAfterTheBurnRateIsRaised() {
        FleetFile file = fleetFile();
        NavigableArea water = new NavigableArea("Gulf", file.water());
        Vessel gharial = vessel(file.vessels().stream().filter(v -> v.fuelT() == 750).findFirst().orElseThrow());
        RouteResult toMuscat = router.findRoute(gharial.getPosition(), port(file, "MCT-1"), water, List.of());
        for (FleetFile.PortRecord port : file.ports()) {
            RouteResult route = router.findRoute(gharial.getPosition(), port.position(), water, List.of());
            assertTrue(service.isSufficient(route, gharial), "default settings, port " + port.code());
        }

        service.setDefaultBurnPerNm(2.0);

        assertFalse(service.isSufficient(toMuscat, gharial), "2 t/NM plus the reserve exceeds 750 t");
        service.setMinimumReserveT(0);
        service.setDefaultBurnPerNm(1.0);
        assertTrue(service.isSufficient(toMuscat, gharial));
    }

    @Test
    void everyOtherVesselHasEnoughFuelForKuwaitToMuscatAtTheDefaults() {
        FleetFile file = fleetFile();
        NavigableArea water = new NavigableArea("Gulf", file.water());
        RouteResult route = router.findRoute(port(file, "KWT-1"), port(file, "MCT-1"), water, List.of());

        for (FleetFile.VesselRecord record : file.vessels()) {
            if (record.fuelT() != 750) {
                assertTrue(service.isSufficient(route, vessel(record)), record.code());
            }
        }
    }
}
