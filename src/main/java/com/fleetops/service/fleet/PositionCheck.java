package com.fleetops.service.fleet;

import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.NavigableArea;
import com.fleetops.domain.model.SystemSetting;
import com.fleetops.exception.ValidationException;
import com.fleetops.repository.SettingsRepository;
import java.util.Objects;

/** Decides whether a position lies in the navigable water, allowing a small configurable tolerance (FR-14, FR-71). */
public class PositionCheck {

    public static final String TOLERANCE_KEY = "position.tolerance.nm";
    public static final double DEFAULT_TOLERANCE_NM = 0.5;
    public static final double MAX_TOLERANCE_NM = 10.0;

    private final SettingsRepository settings;

    /** Creates the check. */
    public PositionCheck(SettingsRepository settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /** Returns the tolerance currently configured. */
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

    /** Tells how far a position lies outside the navigable water. */
    public double distanceOutsideNm(NavigableArea area, GeoPoint position) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(position, "position");
        return area.distanceNmTo(position);
    }

    /** Tells whether a position counts as inside the navigable water with the given tolerance. */
    public boolean isInWater(NavigableArea area, GeoPoint position, double toleranceNm) {
        return distanceOutsideNm(area, position) <= toleranceNm;
    }

    private static ValidationException invalid(String value) {
        return new ValidationException(TOLERANCE_KEY, "The setting " + TOLERANCE_KEY + " must be a number of nautical miles from 0 to "
                + MAX_TOLERANCE_NM + " but is \"" + value + "\".");
    }
}
