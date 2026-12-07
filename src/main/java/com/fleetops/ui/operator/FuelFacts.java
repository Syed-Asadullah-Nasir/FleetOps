package com.fleetops.ui.operator;

import com.fleetops.ui.map.MapFormat;
import java.util.Locale;

/** Fuel numbers of the operator's fuel panel (FR-33, FR-34). */
public record FuelFacts(double reserveT, double rangeNm) {

    /** Returns the reserve, for example "500 t". */
    public String reserve() {
        return MapFormat.fuel(reserveT);
    }

    /** Returns the range, for example "7,100 NM", "Unlimited" or "0 NM (no fuel above the reserve)". */
    public String range() {
        if (Double.isInfinite(rangeNm)) {
            return "Unlimited: this vessel burns no fuel";
        }
        String nm = String.format(Locale.ROOT, "%,d NM", Math.round(Math.max(0, rangeNm)));
        return belowReserve() ? nm + " (no fuel above the reserve)" : nm;
    }

    /** Returns whether the fuel on board does not exceed the reserve, shown as a warning. */
    public boolean belowReserve() {
        return !Double.isInfinite(rangeNm) && rangeNm <= 0;
    }
}
