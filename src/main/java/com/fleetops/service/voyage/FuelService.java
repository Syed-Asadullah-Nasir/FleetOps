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

/** Fuel estimates, the fuel check and the fuel settings (FR-33 to FR-37, FR-77, FR-79). */
public class FuelService {

    public static final String BURN_KEY = "fuel.burn.default.t_per_nm";
    public static final String RESERVE_KEY = "fuel.reserve.min.t";
    public static final double DEFAULT_BURN_PER_NM = 1.0;
    public static final double DEFAULT_RESERVE_T = 100.0;
    public static final double RANGE_REFERENCE_NM = 100.0;

    private final SettingsRepository settings;
    private final AuthService auth;
    private FuelStrategy strategy;

    /** Creates the service with the distance-based strategy, which reads the default burn rate from the settings. */
    public FuelService(SettingsRepository settings, AuthService auth) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = new DistanceBasedFuelStrategy(this::defaultBurnPerNm);
    }

    /** Creates the service with a given strategy. */
    public FuelService(SettingsRepository settings, AuthService auth, FuelStrategy strategy) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.auth = Objects.requireNonNull(auth, "auth");
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    /** Replaces the way the fuel is estimated (Strategy pattern, NFR-16). */
    public void setStrategy(FuelStrategy fuelStrategy) {
        this.strategy = Objects.requireNonNull(fuelStrategy, "fuelStrategy");
    }

    /** Returns the default burn rate for vessels without their own rate (FR-33). */
    public double defaultBurnPerNm() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return read(BURN_KEY, DEFAULT_BURN_PER_NM, false, VesselService.MAX_BURN_T_PER_NM);
    }

    /** Returns the minimum fuel reserve (FR-33). */
    public double minimumReserveT() {
        AccessControl.requireLoggedIn(auth.currentUser());
        return read(RESERVE_KEY, DEFAULT_RESERVE_T, true, VesselService.MAX_FUEL_T);
    }

    /** Sets the default burn rate (FR-33). */
    public void setDefaultBurnPerNm(double tonsPerNm) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        write(BURN_KEY, check(tonsPerNm, BURN_KEY, "The default burn rate", false, VesselService.MAX_BURN_T_PER_NM), admin);
    }

    /** Sets the minimum fuel reserve (FR-33). */
    public void setMinimumReserveT(double tons) {
        User admin = AccessControl.requireRole(auth.currentUser(), Role.ADMINISTRATOR);
        write(RESERVE_KEY, check(tons, RESERVE_KEY, "The minimum reserve", true, VesselService.MAX_FUEL_T), admin);
    }

    /** Estimates the fuel a vessel needs for a route, without the reserve (FR-34). */
    public double estimate(RouteResult route, Vessel vessel) {
        AccessControl.requireLoggedIn(auth.currentUser());
        return strategy.estimateFuel(route, vessel);
    }

    /** Compares the fuel on board with the estimate plus the reserve (FR-34). */
    public FuelCheck check(RouteResult route, Vessel vessel) {
        double estimate = estimate(route, vessel);
        return new FuelCheck(estimate, minimumReserveT(), vessel.getFuelCurrentT());
    }

    /** Returns how far a vessel can sail with the fuel on board above the reserve (FR-34, FR-79). */
    public double rangeNm(Vessel vessel) {
        Objects.requireNonNull(vessel, "vessel");
        RouteResult reference = RouteResult.of(List.of(new GeoPoint(0, 0), new GeoPoint(0, RANGE_REFERENCE_NM / 60.0)), 0);
        double perNm = estimate(reference, vessel) / reference.getDistanceNm();
        double usable = Math.max(0.0, vessel.getFuelCurrentT() - minimumReserveT());
        return perNm > 0 ? usable / perNm : Double.POSITIVE_INFINITY;
    }

    /** Tells whether the fuel on board covers a route plus the reserve (FR-34, FR-79). */
    public boolean isSufficient(RouteResult route, Vessel vessel) {
        return check(route, vessel).isSufficient();
    }

    /** Makes sure a vessel has fuel on board, before it is assigned to a voyage (FR-77). */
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
