package com.fleetops.service.voyage;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.SettingsRepository;
import com.fleetops.security.AccessControl;
import com.fleetops.service.auth.AuthService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.strategy.fuel.DistanceBasedFuelStrategy;
import com.fleetops.strategy.fuel.FuelStrategy;
import com.fleetops.strategy.route.RouteResult;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Fuel estimates, the fuel check and the fuel settings (FR-33 to FR-37, FR-77, FR-79).
 *
 * <p>The estimate comes from a {@link FuelStrategy}; by default it is distance times burn rate. The
 * burn rate is the vessel's own rate or, if it has none, the default from the system settings. The
 * fuel is sufficient when the fuel on board covers the estimate plus the minimum reserve (FR-34).
 *
 * <p>Only the Administrator may change the settings (FR-33); every logged-in user may read them and use
 * the estimates. Each method checks the role itself (NFR-11). A setting that was never stored falls back
 * to {@value #DEFAULT_BURN_PER_NM} t/NM and {@value #DEFAULT_RESERVE_T} t.
 */
public class FuelService {

    /** Name of the setting that holds the default burn rate in tons per nautical mile. */
    public static final String BURN_KEY = "fuel.burn.default.t_per_nm";

    /** Name of the setting that holds the minimum fuel reserve in tons. */
    public static final String RESERVE_KEY = "fuel.reserve.min.t";

    /** Default burn rate used when the setting does not exist, in tons per nautical mile. */
    public static final double DEFAULT_BURN_PER_NM = 1.0;

    /** Minimum reserve used when the setting does not exist, in tons. */
    public static final double DEFAULT_RESERVE_T = 100.0;

    /** Length of the reference leg used to work out the fuel range, in nautical miles. */
    public static final double RANGE_REFERENCE_NM = 100.0;

    private final SettingsRepository settings;
    private final AuthService auth;
    private FuelStrategy strategy;

    /**
     * Creates the service with the distance-based strategy, which reads the default burn rate from the
     * settings.
     *
     * @param settings where the fuel settings are stored
     * @param auth tells who is logged in
     */
    public FuelService(SettingsRepository settings, AuthService auth) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = new DistanceBasedFuelStrategy(this::defaultBurnPerNm);
    }

    /**
     * Creates the service with a given strategy. To build a strategy that uses the default burn rate of
     * the settings, pass {@code fuelService::defaultBurnPerNm}, so create the service first and then
     * call {@link #setStrategy(FuelStrategy)}.
     *
     * @param settings where the fuel settings are stored
     * @param auth tells who is logged in
     * @param strategy how the fuel is estimated
     */
    public FuelService(SettingsRepository settings, AuthService auth, FuelStrategy strategy) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    /**
     * Replaces the way the fuel is estimated (Strategy pattern, NFR-16).
     *
     * @param fuelStrategy the new strategy
     */
    public void setStrategy(FuelStrategy fuelStrategy) {
        this.strategy = Objects.requireNonNull(fuelStrategy, "fuelStrategy");
    }

    /**
     * Returns the default burn rate for vessels without their own rate (FR-33).
     *
     * @return the burn rate in tons per nautical mile
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws ValidationException if the stored setting is not a number from 0 (excluded) to
     *         {@value com.fleetops.service.fleet.VesselService#MAX_BURN_T_PER_NM}
     */
    public double defaultBurnPerNm() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return read(BURN_KEY, DEFAULT_BURN_PER_NM, false, VesselService.MAX_BURN_T_PER_NM);
    }

    /**
     * Returns the minimum fuel reserve (FR-33).
     *
     * @return the reserve in tons
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws ValidationException if the stored setting is not a number from 0 to
     *         {@value com.fleetops.service.fleet.VesselService#MAX_FUEL_T}
     */
    public double minimumReserveT() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return read(RESERVE_KEY, DEFAULT_RESERVE_T, true, VesselService.MAX_FUEL_T);
    }

    /**
     * Sets the default burn rate (FR-33).
     *
     * @param tonsPerNm the burn rate in tons per nautical mile, greater than 0
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the rate is not a number in the allowed range
     */
    public void setDefaultBurnPerNm(double tonsPerNm) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        write(BURN_KEY, check(tonsPerNm, BURN_KEY, "The default burn rate", false, VesselService.MAX_BURN_T_PER_NM), admin);
    }

    /**
     * Sets the minimum fuel reserve (FR-33).
     *
     * @param tons the reserve in tons, 0 or more
     * @throws com.fleetops.exception.AccessDeniedException if the current user is not an Administrator
     * @throws ValidationException if the reserve is not a number in the allowed range
     */
    public void setMinimumReserveT(double tons) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        write(RESERVE_KEY, check(tons, RESERVE_KEY, "The minimum reserve", true, VesselService.MAX_FUEL_T), admin);
    }

    /**
     * Estimates the fuel a vessel needs for a route, without the reserve (FR-34).
     *
     * @param route the route; it must have been found
     * @param vessel the vessel
     * @return the fuel in tons
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the route was not found or the burn rate is not usable
     */
    public double estimate(RouteResult route, Vessel vessel) {
        AccessControl.requireLoggedIn(auth.currentUser());
        return strategy.estimateFuel(route, vessel);
    }

    /**
     * Compares the fuel on board with the estimate plus the reserve (FR-34). Call it again whenever the
     * route changes, for example after a diversion or recalculation (FR-36).
     *
     * @param route the route; it must have been found
     * @param vessel the vessel
     * @return the estimate, the reserve, the fuel on board, and whether it is sufficient (FR-35, FR-37)
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the route was not found or the burn rate is not usable
     */
    public FuelCheck check(RouteResult route, Vessel vessel) {
        double estimate = estimate(route, vessel);
        return new FuelCheck(estimate, minimumReserveT(), vessel.getFuelCurrentT());
    }

    /**
     * Returns how far a vessel can sail with the fuel on board above the reserve (FR-34, FR-79). The fuel
     * per nautical mile is taken from the strategy's estimate for a reference leg of
     * {@value #RANGE_REFERENCE_NM} NM, so this assumes that the estimate grows in proportion to the
     * distance, which holds for both strategies of this system.
     *
     * @param vessel the vessel
     * @return the range in nautical miles, 0 if the fuel on board does not exceed the reserve, infinite if
     *         the strategy needs no fuel
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the burn rate is not usable
     */
    public double rangeNm(Vessel vessel) {
        Objects.requireNonNull(vessel, "vessel");
        RouteResult reference = RouteResult.of(List.of(new GeoPoint(0, 0), new GeoPoint(0, RANGE_REFERENCE_NM / 60.0)), 0);
        double perNm = estimate(reference, vessel) / reference.getDistanceNm();
        double usable = Math.max(0.0, vessel.getFuelCurrentT() - minimumReserveT());
        return perNm > 0 ? usable / perNm : Double.POSITIVE_INFINITY;
    }

    /**
     * Tells whether the fuel on board covers a route plus the reserve (FR-34, FR-79).
     *
     * @param route the route; it must have been found
     * @param vessel the vessel
     * @return {@code true} if the fuel is sufficient
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws IllegalArgumentException if the route was not found or the burn rate is not usable
     */
    public boolean isSufficient(RouteResult route, Vessel vessel) {
        return check(route, vessel).isSufficient();
    }

    /**
     * Makes sure a vessel has fuel on board, before it is assigned to a voyage (FR-77).
     *
     * @param vessel the vessel
     * @throws com.fleetops.exception.AuthenticationException if nobody is logged in
     * @throws ValidationException if the vessel has no fuel on board
     */
    public void requireFuelOnBoard(Vessel vessel) {
        AccessControl.requireLoggedIn(auth.currentUser());
        Objects.requireNonNull(vessel, "vessel");
        if (!(vessel.getFuelCurrentT() > 0)) {
            throw new ValidationException("fuelCurrentT", "The vessel " + vessel.getName()
                    + " has no fuel on board and cannot be assigned to a voyage. Please add fuel first.");
        }
    }

    private double read(String key, double fallback, boolean zeroAllowed, double max) {
        SystemSetting setting = settings.get(key);
        if (setting == null || setting.getValue() == null || setting.getValue().isBlank()) {
            return fallback;
        }
        double value;
        try {
            value = Double.parseDouble(setting.getValue().trim());
        } catch (NumberFormatException e) {
            throw invalid(key, setting.getValue(), zeroAllowed, max);
        }
        if (!inRange(value, zeroAllowed, max)) {
            throw invalid(key, setting.getValue(), zeroAllowed, max);
        }
        return value;
    }

    private static double check(double value, String key, String label, boolean zeroAllowed, double max) {
        if (!inRange(value, zeroAllowed, max)) {
            throw new ValidationException(key, label + " must be a number " + (zeroAllowed ? "from 0" : "greater than 0")
                    + " up to " + max + ".");
        }
        return value;
    }

    private static boolean inRange(double value, boolean zeroAllowed, double max) {
        return !Double.isNaN(value) && value <= max && (zeroAllowed ? value >= 0 : value > 0);
    }

    private static ValidationException invalid(String key, String stored, boolean zeroAllowed, double max) {
        return new ValidationException(key, "The setting " + key + " must be a number " + (zeroAllowed ? "from 0" : "greater than 0")
                + " up to " + max + " but is \"" + stored + "\". Please correct it in the settings.");
    }

    private void write(String key, double value, User admin) {
        String text = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
        SystemSetting setting = settings.get(key);
        if (setting == null) {
            settings.save(new SystemSetting(key, text, admin));
        } else {
            setting.setValue(text);
            setting.setUpdatedBy(admin);
            setting.setUpdatedAt(LocalDateTime.now());
            settings.save(setting);
        }
    }
}
