package com.fleetops.ui.operator;

import com.fleetops.ui.map.MapFormat;
import java.util.Locale;

/**
 * The fuel numbers of the Operator's fuel panel (FR-33, FR-34): the minimum reserve and how far the fuel above it
 * lasts. Both come from {@code FuelService} ({@code minimumReserveT()} and {@code rangeNm(vessel)}), the same numbers
 * and rules the Dispatcher's fuel check and diversion options use; this record only words them, rounded as the
 * Dispatcher's "Fuel range" line. Pure, unit-tested.
 *
 * @param reserveT the minimum reserve in tons
 * @param rangeNm how far the fuel above the reserve lasts in nautical miles; 0 when the fuel on board does not exceed
 *        the reserve, infinite when the vessel burns no fuel (the service's rules)
 */
public record FuelFacts(double reserveT, double rangeNm) {

    /**
     * Returns the reserve, for example "500 t".
     *
     * @return the reserve, for example "500 t"
     */
    public String reserve() {
        return MapFormat.fuel(reserveT);
    }

    /**
     * Returns the range, for example "7,100 NM", "Unlimited" or "0 NM (no fuel above the reserve)".
     *
     * @return the range, for example "7,100 NM", "Unlimited" or "0 NM (no fuel above the reserve)"
     */
    public String range() {
        if (Double.isInfinite(rangeNm)) {
            return "Unlimited: this vessel burns no fuel";
        }
        String nm = String.format(Locale.ROOT, "%,d NM", Math.round(Math.max(0, rangeNm)));
        return belowReserve() ? nm + " (no fuel above the reserve)" : nm;
    }

    /**
     * Returns whether the fuel on board does not exceed the reserve, shown as a warning.
     *
     * @return whether the fuel on board does not exceed the reserve, shown as a warning
     */
    public boolean belowReserve() {
        return !Double.isInfinite(rangeNm) && rangeNm <= 0;
    }
}
