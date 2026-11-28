package com.fleetops.service.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.AccessDeniedException;
import com.fleetops.exception.AuthenticationException;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.service.auth.AuthService;
import com.fleetops.strategy.fuel.FuelStrategy;
import com.fleetops.strategy.fuel.SpeedAdjustedFuelStrategy;
import com.fleetops.strategy.route.RouteResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@Tag("unit")
class FuelServiceTest {

    private static final User ADMIN = new User("ada", "h", "Ada", Role.ADMINISTRATOR);
    private static final User DISPATCHER = new User("dina", "h", "Dina", Role.DISPATCHER);
    private static final User OPERATOR = new User("omar", "h", "Omar", Role.VESSEL_OPERATOR);

    private SettingsRepository settings;
    private AuthService auth;
    private FuelService service;
    private final Map<String, SystemSetting> stored = new HashMap<>();

    @BeforeEach
    void setUp() {
        settings = mock(SettingsRepository.class);
        auth = mock(AuthService.class);
        service = new FuelService(settings, auth);
        when(auth.currentUser()).thenReturn(ADMIN);
        when(settings.get(any())).thenAnswer(call -> stored.get(call.<String>getArgument(0)));
        when(settings.save(any(SystemSetting.class))).thenAnswer(call -> {
            SystemSetting s = call.getArgument(0);
            stored.put(s.getKey(), s);
            return s;
        });
    }

    private static Vessel vessel(Double ownBurn, double speed, double fuel) {
        Vessel vessel = new Vessel("V-1", "Aurora", "Container", 9000, fuel, 0.5, speed, new GeoPoint(25, 55));
        vessel.setFuelBurnPerNm(ownBurn);
        return vessel;
    }

    /** A route of exactly 600 nautical miles' worth of distance, give or take rounding of the sphere. */
    private static RouteResult route() {
        return RouteResult.of(List.of(new GeoPoint(0, 50), new GeoPoint(0, 60)), 0);
    }

    private void setting(String key, String value) {
        stored.put(key, new SystemSetting(key, value, ADMIN));
    }

    private static void assertField(String field, org.junit.jupiter.api.function.Executable action) {
        ValidationException e = assertThrows(ValidationException.class, action);
        assertEquals(field, e.getField(), e.getMessage());
    }

    // --- settings (FR-33) ----------------------------------------------------------------------------

    @Test
    void withoutStoredSettingsTheDocumentedDefaultsApply() {
        assertEquals(FuelService.DEFAULT_BURN_PER_NM, service.defaultBurnPerNm());
        assertEquals(FuelService.DEFAULT_RESERVE_T, service.minimumReserveT());
        assertEquals(1.0, FuelService.DEFAULT_BURN_PER_NM);
        assertEquals(100.0, FuelService.DEFAULT_RESERVE_T);
    }

    @Test
    void blankStoredSettingsFallBackToTheDefaults() {
        setting(FuelService.BURN_KEY, "  ");
        setting(FuelService.RESERVE_KEY, "");

        assertEquals(1.0, service.defaultBurnPerNm());
        assertEquals(100.0, service.minimumReserveT());
    }

    @Test
    void storedSettingsAreRead() {
        setting(FuelService.BURN_KEY, " 0.35 ");
        setting(FuelService.RESERVE_KEY, "42.5");

        assertEquals(0.35, service.defaultBurnPerNm());
        assertEquals(42.5, service.minimumReserveT());
    }

    @Test
    void corruptStoredSettingsAreReportedWithTheirKey() {
        setting(FuelService.BURN_KEY, "lots");
        setting(FuelService.RESERVE_KEY, "-5");

        assertField(FuelService.BURN_KEY, () -> service.defaultBurnPerNm());
        assertField(FuelService.RESERVE_KEY, () -> service.minimumReserveT());
        setting(FuelService.BURN_KEY, "0");
        setting(FuelService.RESERVE_KEY, "NaN");
        assertField(FuelService.BURN_KEY, () -> service.defaultBurnPerNm());
        assertField(FuelService.RESERVE_KEY, () -> service.minimumReserveT());
        setting(FuelService.BURN_KEY, "99999");
        assertField(FuelService.BURN_KEY, () -> service.defaultBurnPerNm());
    }

    @Test
    void theAdministratorChangesBothSettings() {
        service.setDefaultBurnPerNm(0.4);
        service.setMinimumReserveT(0);

        assertEquals("0.4", stored.get(FuelService.BURN_KEY).getValue());
        assertEquals("0", stored.get(FuelService.RESERVE_KEY).getValue());
        assertSame(ADMIN, stored.get(FuelService.BURN_KEY).getUpdatedBy());
        assertEquals(0.4, service.defaultBurnPerNm());
        assertEquals(0.0, service.minimumReserveT());
    }

    @Test
    void changingASettingAgainUpdatesTheSameRow() {
        service.setDefaultBurnPerNm(0.4);
        SystemSetting first = stored.get(FuelService.BURN_KEY);

        service.setDefaultBurnPerNm(0.00005);

        assertSame(first, stored.get(FuelService.BURN_KEY));
        assertEquals("0.00005", first.getValue(), "no scientific notation in the stored text");
    }

    @Test
    void invalidSettingsAreRejectedAndNothingIsSaved() {
        assertField(FuelService.BURN_KEY, () -> service.setDefaultBurnPerNm(0));
        assertField(FuelService.BURN_KEY, () -> service.setDefaultBurnPerNm(-1));
        assertField(FuelService.BURN_KEY, () -> service.setDefaultBurnPerNm(Double.NaN));
        assertField(FuelService.BURN_KEY, () -> service.setDefaultBurnPerNm(10_000));
        assertField(FuelService.RESERVE_KEY, () -> service.setMinimumReserveT(-0.1));
        assertField(FuelService.RESERVE_KEY, () -> service.setMinimumReserveT(Double.NaN));
        assertField(FuelService.RESERVE_KEY, () -> service.setMinimumReserveT(1e9));
        verify(settings, never()).save(any());
    }

    @Test
    void onlyAdministratorsChangeSettingsButEveryLoggedInUserReadsThem() {
        for (User other : List.of(DISPATCHER, OPERATOR)) {
            when(auth.currentUser()).thenReturn(other);
            assertThrows(AccessDeniedException.class, () -> service.setDefaultBurnPerNm(0.4));
            assertThrows(AccessDeniedException.class, () -> service.setMinimumReserveT(10));
            assertEquals(1.0, service.defaultBurnPerNm());
            assertEquals(100.0, service.minimumReserveT());
        }
        verify(settings, never()).save(any());
    }

    @Test
    void nobodyLoggedInIsNotAuthenticated() {
        when(auth.currentUser()).thenReturn(null);
        Vessel vessel = vessel(null, 14, 500);

        assertThrows(AuthenticationException.class, () -> service.defaultBurnPerNm());
        assertThrows(AuthenticationException.class, () -> service.minimumReserveT());
        assertThrows(AuthenticationException.class, () -> service.setMinimumReserveT(1));
        assertThrows(AuthenticationException.class, () -> service.estimate(route(), vessel));
        assertThrows(AuthenticationException.class, () -> service.check(route(), vessel));
        assertThrows(AuthenticationException.class, () -> service.isSufficient(route(), vessel));
        assertThrows(AuthenticationException.class, () -> service.requireFuelOnBoard(vessel));
    }

    // --- estimate and check (FR-34 to FR-37) ---------------------------------------------------------

    @Test
    void theEstimateUsesTheVesselsOwnRateOrTheSystemDefault() {
        double distance = route().getDistanceNm();

        assertEquals(distance * 0.4, service.estimate(route(), vessel(0.4, 14, 500)), 1e-9);
        assertEquals(distance * 1.0, service.estimate(route(), vessel(null, 14, 500)), 1e-9);
        setting(FuelService.BURN_KEY, "2");
        assertEquals(distance * 2.0, service.estimate(route(), vessel(null, 14, 500)), 1e-9);
    }

    @Test
    void checkReportsEstimateReserveFuelOnBoardAndShortfall() {
        setting(FuelService.BURN_KEY, "0.25");
        setting(FuelService.RESERVE_KEY, "50");
        double estimate = route().getDistanceNm() * 0.25;

        FuelCheck enough = service.check(route(), vessel(null, 14, estimate + 50));
        FuelCheck lacking = service.check(route(), vessel(null, 14, estimate + 20));

        assertEquals(estimate, enough.estimateT(), 1e-9);
        assertEquals(50, enough.reserveT());
        assertTrue(enough.isSufficient());
        assertTrue(!lacking.isSufficient());
        assertEquals(30, lacking.shortfallT(), 1e-6);
        assertEquals(estimate + 20, lacking.onBoardT(), 1e-9);
    }

    @Test
    void isSufficientMatchesTheCheck() {
        Vessel mv7 = vessel(null, 14, 750);   // like MV-7 Gharial of the TA data: 750 t, no own rate
        Vessel rich = vessel(null, 14, 8000);
        RouteResult longRoute = RouteResult.of(List.of(new GeoPoint(29.0, 48.0), new GeoPoint(22.5, 60.0)), 0);

        assertTrue(longRoute.getDistanceNm() > 700, "about 756 NM: " + longRoute.getDistanceNm());
        assertTrue(!service.isSufficient(longRoute, mv7), "756 NM at 1 t/NM plus the 100 t reserve is too much for 750 t");
        assertTrue(service.isSufficient(longRoute, rich));
        assertTrue(service.isSufficient(route(), vessel(null, 14, 1000)));
    }

    @Test
    void aRouteOfLengthZeroOnlyNeedsTheReserve() {
        RouteResult single = RouteResult.of(List.of(new GeoPoint(0, 50)), 0);

        assertTrue(service.isSufficient(single, vessel(null, 14, 100)));
        assertTrue(!service.isSufficient(single, vessel(null, 14, 99)));
    }

    @Test
    void aRouteThatWasNotFoundCannotBeChecked() {
        assertThrows(IllegalArgumentException.class, () -> service.check(RouteResult.notFound("blocked"), vessel(null, 14, 500)));
    }

    // --- strategy (NFR-16) ---------------------------------------------------------------------------

    @Test
    void theStrategyCanBeReplaced() {
        FuelStrategy fixed = (route, vessel) -> 123.0;

        service.setStrategy(fixed);

        assertEquals(123.0, service.estimate(route(), vessel(null, 14, 500)));
    }

    @Test
    void aStrategyCanBeGivenToTheConstructor() {
        FuelService custom = new FuelService(settings, auth, (route, vessel) -> 7.0);

        assertEquals(7.0, custom.estimate(route(), vessel(null, 14, 500)));
        assertEquals(107.0, custom.check(route(), vessel(null, 14, 500)).requiredT());
    }

    @Test
    void aSpeedAdjustedStrategyCanUseTheDefaultRateOfTheSettings() {
        setting(FuelService.BURN_KEY, "0.5");
        service.setStrategy(new SpeedAdjustedFuelStrategy(service::defaultBurnPerNm));

        assertEquals(route().getDistanceNm() * 0.5 * 4, service.estimate(route(), vessel(null, 28, 500)), 1e-9);
    }

    @Test
    void nullsAreRejected() {
        assertThrows(NullPointerException.class, () -> service.setStrategy(null));
        assertThrows(NullPointerException.class, () -> new FuelService(null, auth));
        assertThrows(NullPointerException.class, () -> new FuelService(settings, null));
        assertThrows(NullPointerException.class, () -> new FuelService(settings, auth, null));
        assertThrows(NullPointerException.class, () -> service.requireFuelOnBoard(null));
    }

    // --- fuel on board (FR-77) -----------------------------------------------------------------------

    @Test
    void aVesselWithFuelMayBeAssigned() {
        service.requireFuelOnBoard(vessel(null, 14, 0.01));
    }

    @Test
    void aVesselWithZeroFuelIsRejectedWithAClearMessage() {
        ValidationException e = assertThrows(ValidationException.class, () -> service.requireFuelOnBoard(vessel(null, 14, 0)));

        assertEquals("fuelCurrentT", e.getField());
        assertTrue(e.getMessage().contains("Aurora"), e.getMessage());
        assertTrue(e.getMessage().contains("no fuel on board"), e.getMessage());
    }

    @Test
    void aVesselWithNegativeOrMissingFuelIsRejectedToo() {
        assertField("fuelCurrentT", () -> service.requireFuelOnBoard(vessel(null, 14, -1)));
        assertField("fuelCurrentT", () -> service.requireFuelOnBoard(vessel(null, 14, Double.NaN)));
    }

    @Test
    void theSavedSettingIsTheOneThatWasBuilt() {
        service.setMinimumReserveT(12);
        ArgumentCaptor<SystemSetting> saved = ArgumentCaptor.forClass(SystemSetting.class);

        verify(settings).save(saved.capture());

        assertEquals(FuelService.RESERVE_KEY, saved.getValue().getKey());
        assertEquals("12", saved.getValue().getValue());
    }

    // --- fuel range (FR-34, FR-79) -------------------------------------------------------------------

    @Test
    void theRangeIsTheFuelAboveTheReserveDividedByTheBurnRate() {
        assertEquals((600 - 100) / 0.5, service.rangeNm(vessel(0.5, 14, 600)), 1e-6);
    }

    @Test
    void fuelAtOrBelowTheReserveGivesNoRange() {
        assertEquals(0.0, service.rangeNm(vessel(0.5, 14, 100)));
        assertEquals(0.0, service.rangeNm(vessel(0.5, 14, 40)));
    }

    @Test
    void theRangeFollowsTheSpeedAdjustedStrategyToo() {
        service.setStrategy(new SpeedAdjustedFuelStrategy(service::defaultBurnPerNm));
        Vessel fast = vessel(null, 28, 900);
        double perNm = service.estimate(route(), fast) / route().getDistanceNm();

        assertEquals((900 - 100) / perNm, service.rangeNm(fast), 1e-6);
    }

    @Test
    void theRangeNeedsALoggedInUser() {
        when(auth.currentUser()).thenReturn(null);

        assertThrows(AuthenticationException.class, () -> service.rangeNm(vessel(0.5, 14, 600)));
    }
}
