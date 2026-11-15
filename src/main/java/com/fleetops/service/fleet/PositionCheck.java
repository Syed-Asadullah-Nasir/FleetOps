package com.fleetops.service.fleet;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.SettingsRepository;
import java.util.Objects;

/**
 * Decides whether a position lies in the navigable water, allowing a small configurable tolerance
 * (FR-14, FR-71).
 *
 * <p>A position counts as inside if it is in the polygon or at most the tolerance outside it. The
 * tolerance is the system setting {@value #TOLERANCE_KEY} in nautical miles; without the setting
 * {@value #DEFAULT_TOLERANCE_NM} NM is used. Allowed values are 0 to {@value #MAX_TOLERANCE_NM} NM.
 */
public class PositionCheck {

    /** Name of the system setting that holds the tolerance in nautical miles. */
    public static final String TOLERANCE_KEY = "position.tolerance.nm";

    /** Tolerance used when the setting does not exist. */
    public static final double DEFAULT_TOLERANCE_NM = 0.5;

    /** Largest allowed tolerance; the tolerance is meant to be small. */
    public static final double MAX_TOLERANCE_NM = 10.0;

    private final SettingsRepository settings;

    /**
     * Creates the check.
     *
     * @param settings where the tolerance setting is stored
     */
    public PositionCheck(SettingsRepository settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /**
     * Returns the tolerance currently configured.
     *
     * @return the tolerance in nautical miles
     * @throws ValidationException if the stored setting is not a number from 0 to {@value #MAX_TOLERANCE_NM}
     */
    public double toleranceNm() {
        SystemSetting setting = settings.get(TOLERANCE_KEY);
        if (setting == null || setting.getValue() == null || setting.getValue().isBlank()) {
            return DEFAULT_TOLERANCE_NM;
        }
        double value;
        try {
            value = Double.parseDouble(setting.getValue().trim());
        } catch (NumberFormatException e) {
            throw invalid(setting.getValue());
        }
        if (Double.isNaN(value) || value < 0 || value > MAX_TOLERANCE_NM) {
            throw invalid(setting.getValue());
        }
        return value;
    }

    /**
     * Tells how far a position lies outside the navigable water.
     *
     * @param area the navigable water
     * @param position the position
     * @return {@code 0} if inside, otherwise the distance in nautical miles
     */
    public double distanceOutsideNm(NavigableArea area, GeoPoint position) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(position, "position");
        return area.distanceNmTo(position);
    }

    /**
     * Tells whether a position counts as inside the navigable water with the given tolerance.
     *
     * @param area the navigable water
     * @param position the position
     * @param toleranceNm the tolerance in nautical miles, see {@link #toleranceNm()}
     * @return {@code true} if the position is inside or at most {@code toleranceNm} outside
     */
    public boolean isInWater(NavigableArea area, GeoPoint position, double toleranceNm) {
        return distanceOutsideNm(area, position) <= toleranceNm;
    }

    private static ValidationException invalid(String value) {
        return new ValidationException(TOLERANCE_KEY, "The setting " + TOLERANCE_KEY + " must be a number of nautical miles from 0 to "
                + MAX_TOLERANCE_NM + " but is \"" + value + "\".");
    }
}
